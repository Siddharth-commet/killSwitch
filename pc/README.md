# KillSwitch

Desktop application time-budget tracker and process enforcer built in Java using the **Java 9 `ProcessHandle` API**, **SQLite (`sqlite-jdbc`)**, **Swing + SystemTray**, and **`jpackage`**.

## Architecture

- **Database & Schema** (`src/main/resources/db/schema.sql`, `com.killswitch.db.DatabaseManager`)
  - `applications`: tracked desktop applications keyed by normalized executable name (e.g. `notepad.exe`).
  - `rules`: per-application daily budget, near-limit warning threshold, graceful close grace period, descendant termination flag, and enable toggle.
  - `usage_sessions`: contiguous active wall-clock sessions per application and date (multi-process apps are deduplicated so multiple worker PIDs do not overcount; sessions split cleanly across midnight).
  - `violations`: audit log of near-limit warnings and termination outcomes (`WARNED`, `GRACEFUL_TERMINATED`, `FORCE_TERMINATED`, `TERMINATION_FAILED`).
- **DAO Layer** (`com.killswitch.dao`): `ApplicationDao`, `RuleDao`, `UsageSessionDao`, `ViolationDao` and JDBC implementations.
- **Process Layer** (`com.killswitch.process`):
  - `JavaProcessHandleScanner` scans `ProcessHandle.allProcesses()`.
  - `WindowsInstalledAppDiscovery` discovers installed Windows apps from Start Menu shortcuts, Registry `Uninstall` keys, and `App Paths` so you can add apps to the watchlist even when they aren't running.
  - `JavaProcessTerminator` invokes `ProcessHandle.destroy()`, awaits `onExit()` for the configured grace period, and falls back to `destroyForcibly()` (optionally terminating `descendants()`).
- **Service Layer** (`com.killswitch.service`): `RuleService`, `UsageTrackerService`, `EnforcementService`, `ReportService`, `MonitorCoordinator`.
- **Desktop UI** (`com.killswitch.ui`): Swing dashboard (`MainFrame`), rule editor (`AppRuleDialog`), installed Windows apps browser (`InstalledAppsDialog`), live running-process picker (`RunningProcessesDialog`), and `SystemTray` integration (`TrayManager`).

## Build, Test, and Run

```powershell
# Compile and run unit & integration tests
.\gradlew.bat test --no-daemon

# Launch the desktop app
.\gradlew.bat run --no-daemon

# Print the 7-day weekly Markdown report to stdout
.\gradlew.bat run --args="--report" --no-daemon

# Package a self-contained Windows desktop executable (build/dist/KillSwitch/KillSwitch.exe)
.\gradlew.bat packageAppImage --no-daemon
```

## CLI Options

- `--db=<path>` — Custom SQLite database path (default: `~/.killswitch/killswitch.db`).
- `--poll-seconds=<n>` — Process polling interval in seconds (default: `2`).
- `--report` — Print the current 7-day Markdown usage report and exit.
- `--headless` — Run monitoring & enforcement in the background without opening a GUI window.
