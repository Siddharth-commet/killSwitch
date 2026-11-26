package com.killswitch.process;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WindowsInstalledAppDiscoveryTest {

    @TempDir
    Path tempDir;

    @Test
    void parsesAndResolvesShortcutsAppPathsAndInstallLocations() throws Exception {
        Path appDir = Files.createDirectory(tempDir.resolve("MyCoolApp"));
        Files.createFile(appDir.resolve("unins000.exe"));
        Files.createFile(appDir.resolve("crashpad_helper.exe"));
        Path mainExe = Files.createFile(appDir.resolve("MyCoolApp.exe"));

        List<String> lines = List.of(
                "APPPATH\tfirefox.exe\tC:\\Program Files\\Mozilla Firefox\\firefox.exe\t",
                "LNK\tMozilla Firefox\tC:\\Program Files\\Mozilla Firefox\\firefox.exe\t",
                "LNK\tDiscord\tC:\\Users\\demo\\AppData\\Local\\Discord\\Update.exe\t--processStart Discord.exe",
                "UNINSTALL\tWinRAR 7.22\t\"C:\\Program Files\\WinRAR\\WinRAR.exe\",0\tC:\\Program Files\\WinRAR",
                "UNINSTALL\tMozilla Maintenance Service\tC:\\Program Files (x86)\\Mozilla Maintenance Service\\Uninstall.exe,0\t",
                "UNINSTALL\tMy Cool App\t" + appDir.resolve("app.ico") + "\t" + appDir
        );

        List<InstalledApp> apps = WindowsInstalledAppDiscovery.parseAndResolve(lines);

        assertThat(apps).extracting(InstalledApp::executableName)
                .containsExactlyInAnyOrder("discord.exe", "firefox.exe", "mycoolapp.exe", "winrar.exe")
                .doesNotContain("uninstall.exe", "unins000.exe", "crashpad_helper.exe");

        InstalledApp firefox = apps.stream()
                .filter(a -> a.executableName().equals("firefox.exe"))
                .findFirst()
                .orElseThrow();
        assertThat(firefox.displayName()).isEqualTo("Mozilla Firefox");
        assertThat(firefox.source()).isEqualTo("Start Menu");

        InstalledApp discord = apps.stream()
                .filter(a -> a.executableName().equals("discord.exe"))
                .findFirst()
                .orElseThrow();
        assertThat(discord.displayName()).isEqualTo("Discord");

        InstalledApp custom = apps.stream()
                .filter(a -> a.executableName().equals("mycoolapp.exe"))
                .findFirst()
                .orElseThrow();
        assertThat(custom.executablePath()).isEqualTo(mainExe.toAbsolutePath().toString());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void discoversInstalledApplicationsOnWindows() {
        WindowsInstalledAppDiscovery discovery = new WindowsInstalledAppDiscovery();
        List<InstalledApp> apps = discovery.discoverInstalledApps();

        assertThat(apps).isNotEmpty();
        assertThat(apps).allSatisfy(app -> {
            assertThat(app.displayName()).isNotBlank();
            assertThat(app.executableName()).endsWith(".exe");
        });
    }
}
