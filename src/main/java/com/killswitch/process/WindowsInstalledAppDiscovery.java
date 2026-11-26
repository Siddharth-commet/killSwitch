package com.killswitch.process;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Discovers installed Windows applications by combining:
 * 1) Start Menu shortcuts (.lnk),
 * 2) Windows Registry Uninstall entries, and
 * 3) Windows Registry App Paths.
 */
public class WindowsInstalledAppDiscovery implements InstalledAppDiscovery {
    private static final Logger log = LoggerFactory.getLogger(WindowsInstalledAppDiscovery.class);
    private static final int DISCOVERY_TIMEOUT_SECONDS = 20;
    private static final Pattern SQUIRREL_PROCESS_START =
            Pattern.compile("--processStart\\s+\"?([^\"]+\\.exe)\"?", Pattern.CASE_INSENSITIVE);

    private static final List<String> IGNORED_EXE_SUBSTRINGS = List.of(
            "unins", "uninstall", "setup", "install", "updater", "crashpad",
            "crashreport", "elevate", "vc_redist", "dxsetup", "redist", "helper"
    );

    private static final String POWERSHELL_SCRIPT = """
            [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
            $ErrorActionPreference = 'SilentlyContinue'
            $sh = New-Object -ComObject WScript.Shell
            $menuRoots = @(
              "$env:ProgramData\\Microsoft\\Windows\\Start Menu\\Programs",
              "$env:APPDATA\\Microsoft\\Windows\\Start Menu\\Programs"
            )
            foreach ($root in $menuRoots) {
              if (Test-Path $root) {
                Get-ChildItem -Path $root -Filter '*.lnk' -Recurse | ForEach-Object {
                  $sc = $sh.CreateShortcut($_.FullName)
                  $target = $sc.TargetPath
                  $args = $sc.Arguments
                  if ($target -and $target.EndsWith('.exe', [System.StringComparison]::OrdinalIgnoreCase)) {
                    $name = ($_.BaseName -replace "[\\r\\n\\t]", " ").Trim()
                    $tClean = ($target -replace "[\\r\\n\\t]", " ").Trim()
                    $aClean = ($args -replace "[\\r\\n\\t]", " ").Trim()
                    Write-Output ("LNK`t$name`t$tClean`t$aClean")
                  }
                }
              }
            }
            $appPathRoots = @(
              'HKLM:\\Software\\Microsoft\\Windows\\CurrentVersion\\App Paths\\*',
              'HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\App Paths\\*'
            )
            Get-ItemProperty $appPathRoots | ForEach-Object {
              $exeKey = ($_.PSChildName -replace "[\\r\\n\\t]", " ").Trim()
              $pathVal = ($_.'(default)' -replace "[\\r\\n\\t]", " ").Trim()
              if ($exeKey -and $pathVal) {
                Write-Output ("APPPATH`t$exeKey`t$pathVal`t")
              }
            }
            $uninstallRoots = @(
              'HKLM:\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\*',
              'HKLM:\\Software\\Wow6432Node\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\*',
              'HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\*'
            )
            Get-ItemProperty $uninstallRoots | Where-Object {
              $_.DisplayName -and ($_.SystemComponent -ne 1) -and (-not $_.ParentKeyName)
            } | ForEach-Object {
              $dn = ($_.DisplayName -replace "[\\r\\n\\t]", " ").Trim()
              $di = ($_.DisplayIcon -replace "[\\r\\n\\t]", " ").Trim()
              $il = ($_.InstallLocation -replace "[\\r\\n\\t]", " ").Trim()
              if ($dn -and ($di -or $il)) {
                Write-Output ("UNINSTALL`t$dn`t$di`t$il")
              }
            }
            """;

    @Override
    public List<InstalledApp> discoverInstalledApps() {
        if (!isWindows()) {
            return List.of();
        }
        List<String> lines = runPowerShellDiscovery();
        return parseAndResolve(lines);
    }

    static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private List<String> runPowerShellDiscovery() {
        String encoded = Base64.getEncoder().encodeToString(
                POWERSHELL_SCRIPT.getBytes(StandardCharsets.UTF_16LE)
        );
        ProcessBuilder pb = new ProcessBuilder(
                "powershell.exe",
                "-NoProfile",
                "-NonInteractive",
                "-ExecutionPolicy", "Bypass",
                "-EncodedCommand", encoded
        );
        pb.redirectErrorStream(true);

        List<String> lines = new ArrayList<>();
        try {
            Process process = pb.start();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.isBlank()) {
                        lines.add(line);
                    }
                }
            }
            boolean finished = process.waitFor(DISCOVERY_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                log.warn("Windows installed-app discovery timed out after {}s", DISCOVERY_TIMEOUT_SECONDS);
            }
        } catch (IOException e) {
            log.warn("Failed to run PowerShell installed-app discovery", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Interrupted during installed-app discovery", e);
        }
        return lines;
    }

    /**
     * Parses tab-delimited discovery records and resolves executable names & paths.
     */
    static List<InstalledApp> parseAndResolve(List<String> lines) {
        Map<String, InstalledApp> byExeName = new LinkedHashMap<>();

        for (String line : lines) {
            String[] parts = line.split("\t", -1);
            if (parts.length < 3) {
                continue;
            }
            String rawSource = parts[0].trim();
            String rawName = parts[1].trim();
            String field2 = parts[2].trim();
            String field3 = parts.length >= 4 ? parts[3].trim() : "";

            InstalledApp candidate = switch (rawSource) {
                case "LNK" -> resolveFromShortcut(rawName, field2, field3);
                case "APPPATH" -> resolveFromAppPath(rawName, field2);
                case "UNINSTALL" -> resolveFromUninstall(rawName, field2, field3);
                default -> null;
            };

            if (candidate == null || candidate.executableName().isBlank()) {
                continue;
            }

            byExeName.merge(candidate.executableName(), candidate, WindowsInstalledAppDiscovery::preferBetterEntry);
        }

        List<InstalledApp> result = new ArrayList<>(byExeName.values());
        result.sort(Comparator.comparing(InstalledApp::displayName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(InstalledApp::executableName));
        return result;
    }

    private static InstalledApp resolveFromShortcut(String shortcutName, String targetPath, String args) {
        String cleanTarget = cleanPathString(targetPath);
        if (cleanTarget.isEmpty()) {
            return null;
        }
        String exeName = ProcessSnapshot.normalizeExecutableName(cleanTarget);

        // Handle Squirrel launchers: e.g. Update.exe --processStart Discord.exe
        if ("update.exe".equals(exeName) && args != null && !args.isBlank()) {
            Matcher m = SQUIRREL_PROCESS_START.matcher(args);
            if (m.find()) {
                String actualExe = ProcessSnapshot.normalizeExecutableName(m.group(1));
                if (!actualExe.isEmpty() && !isIgnoredHelperExecutable(actualExe)) {
                    String display = shortcutName.isBlank() ? deriveDisplayName(actualExe) : shortcutName;
                    return new InstalledApp(display, actualExe, cleanTarget, "Start Menu");
                }
            }
        }

        if (!exeName.endsWith(".exe") || isIgnoredHelperExecutable(exeName)) {
            return null;
        }
        String display = shortcutName.isBlank() ? deriveDisplayName(exeName) : shortcutName;
        return new InstalledApp(display, exeName, cleanTarget, "Start Menu");
    }

    private static InstalledApp resolveFromAppPath(String exeKey, String rawPath) {
        String cleanPath = cleanPathString(rawPath);
        String exeName = ProcessSnapshot.normalizeExecutableName(!cleanPath.isEmpty() ? cleanPath : exeKey);
        if (!exeName.endsWith(".exe") || isIgnoredHelperExecutable(exeName)) {
            return null;
        }
        return new InstalledApp(deriveDisplayName(exeName), exeName, cleanPath, "App Paths");
    }

    private static InstalledApp resolveFromUninstall(String displayName, String displayIcon, String installLocation) {
        if (displayName.isBlank()) {
            return null;
        }

        String iconExePath = cleanPathString(displayIcon);
        if (iconExePath.toLowerCase(Locale.ROOT).endsWith(".exe")) {
            String exeName = ProcessSnapshot.normalizeExecutableName(iconExePath);
            if (!exeName.isEmpty() && !isIgnoredHelperExecutable(exeName)) {
                return new InstalledApp(displayName, exeName, iconExePath, "Registry");
            }
        }

        String cleanInstallDir = cleanPathString(installLocation);
        if (!cleanInstallDir.isEmpty()) {
            Optional<Path> found = findBestExecutableInDirectory(Path.of(cleanInstallDir), displayName);
            if (found.isPresent()) {
                Path exePath = found.get();
                String exeName = ProcessSnapshot.normalizeExecutableName(exePath.getFileName().toString());
                return new InstalledApp(displayName, exeName, exePath.toAbsolutePath().toString(), "Registry");
            }
        }

        return null;
    }

    static Optional<Path> findBestExecutableInDirectory(Path directory, String displayName) {
        if (directory == null || !Files.isDirectory(directory)) {
            return Optional.empty();
        }
        try (Stream<Path> walk = Files.walk(directory, 2)) {
            List<Path> candidates = walk
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".exe"))
                    .filter(p -> !isIgnoredHelperExecutable(
                            p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .toList();

            if (candidates.isEmpty()) {
                return Optional.empty();
            }

            String normalizedTitle = displayName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
            return candidates.stream()
                    .max(Comparator.comparingInt(p -> scoreExecutableMatch(p, directory, normalizedTitle)));
        } catch (IOException | SecurityException e) {
            return Optional.empty();
        }
    }

    private static int scoreExecutableMatch(Path candidate, Path rootDir, String normalizedTitle) {
        int score = 0;
        if (candidate.getParent() != null && candidate.getParent().equals(rootDir)) {
            score += 20; // Prefer top-level executable over nested helper binaries
        }
        String base = candidate.getFileName().toString().toLowerCase(Locale.ROOT);
        if (base.endsWith(".exe")) {
            base = base.substring(0, base.length() - 4);
        }
        String cleanBase = base.replaceAll("[^a-z0-9]", "");
        if (!normalizedTitle.isEmpty() && !cleanBase.isEmpty()) {
            if (normalizedTitle.equals(cleanBase)) {
                score += 100;
            } else if (normalizedTitle.contains(cleanBase) || cleanBase.contains(normalizedTitle)) {
                score += 50;
            }
        }
        return score;
    }

    private static InstalledApp preferBetterEntry(InstalledApp existing, InstalledApp incoming) {
        int existingRank = sourceRank(existing);
        int incomingRank = sourceRank(incoming);
        return incomingRank > existingRank ? incoming : existing;
    }

    private static int sourceRank(InstalledApp app) {
        int rank = switch (app.source()) {
            case "Start Menu" -> 30;
            case "Registry" -> 20;
            case "App Paths" -> 10;
            default -> 0;
        };
        if (app.executablePath() != null && !app.executablePath().isBlank()) {
            rank += 5;
        }
        return rank;
    }

    static String cleanPathString(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.startsWith("\"")) {
            int endQuote = s.indexOf('"', 1);
            if (endQuote > 1) {
                s = s.substring(1, endQuote);
            } else {
                s = s.replace("\"", "");
            }
        }
        // Strip trailing icon index such as ",0" or ",-101"
        int commaIdx = s.lastIndexOf(',');
        if (commaIdx > 0) {
            String suffix = s.substring(commaIdx + 1).trim();
            if (suffix.matches("-?\\d+")) {
                s = s.substring(0, commaIdx);
            }
        }
        return s.trim();
    }

    static boolean isIgnoredHelperExecutable(String normalizedExeName) {
        if (normalizedExeName.equals("update.exe")) {
            return true;
        }
        for (String token : IGNORED_EXE_SUBSTRINGS) {
            if (normalizedExeName.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private static String deriveDisplayName(String executableName) {
        String base = executableName.endsWith(".exe")
                ? executableName.substring(0, executableName.length() - 4)
                : executableName;
        if (base.isEmpty()) {
            return executableName;
        }
        return Character.toUpperCase(base.charAt(0)) + base.substring(1);
    }
}
