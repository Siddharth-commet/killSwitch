package com.killswitch;

import com.killswitch.dao.ApplicationDao;
import com.killswitch.dao.JdbcApplicationDao;
import com.killswitch.dao.JdbcRuleDao;
import com.killswitch.dao.JdbcUsageSessionDao;
import com.killswitch.dao.JdbcViolationDao;
import com.killswitch.dao.RuleDao;
import com.killswitch.dao.UsageSessionDao;
import com.killswitch.dao.ViolationDao;
import com.killswitch.db.DatabaseManager;
import com.killswitch.process.InstalledAppDiscovery;
import com.killswitch.process.JavaProcessHandleScanner;
import com.killswitch.process.JavaProcessTerminator;
import com.killswitch.process.ProcessScanner;
import com.killswitch.process.ProcessTerminator;
import com.killswitch.process.WindowsInstalledAppDiscovery;
import com.killswitch.service.EnforcementService;
import com.killswitch.service.MonitorCoordinator;
import com.killswitch.service.ReportService;
import com.killswitch.service.RuleService;
import com.killswitch.service.UsageTrackerService;
import com.killswitch.ui.DesktopNotificationService;
import com.killswitch.ui.MainFrame;
import com.killswitch.ui.TrayManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.nio.file.Path;
import java.time.Clock;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Application entry point wiring SQLite DAOs, ProcessHandle tracking/enforcement services,
 * and the Swing + SystemTray desktop UI.
 */
public final class App {
    private static final Logger log = LoggerFactory.getLogger(App.class);

    private App() {
    }

    public static void main(String[] args) throws InterruptedException {
        Path dbPath = DatabaseManager.defaultDatabasePath();
        long pollSeconds = 2L;
        boolean printReportOnly = false;
        boolean headless = false;

        for (String arg : args) {
            if (arg.startsWith("--db=")) {
                dbPath = Path.of(arg.substring("--db=".length()));
            } else if (arg.startsWith("--poll-seconds=")) {
                pollSeconds = Math.max(1L, Long.parseLong(arg.substring("--poll-seconds=".length())));
            } else if ("--report".equals(arg)) {
                printReportOnly = true;
            } else if ("--headless".equals(arg)) {
                headless = true;
            }
        }

        Clock clock = Clock.systemDefaultZone();
        DatabaseManager db = new DatabaseManager(dbPath);
        db.initializeSchema();

        ApplicationDao applicationDao = new JdbcApplicationDao(db);
        RuleDao ruleDao = new JdbcRuleDao(db);
        UsageSessionDao usageSessionDao = new JdbcUsageSessionDao(db);
        ViolationDao violationDao = new JdbcViolationDao(db);

        ProcessScanner processScanner = new JavaProcessHandleScanner();
        ProcessTerminator processTerminator = new JavaProcessTerminator();
        InstalledAppDiscovery installedAppDiscovery = new WindowsInstalledAppDiscovery();
        DesktopNotificationService notificationService = new DesktopNotificationService();

        RuleService ruleService = new RuleService(applicationDao, ruleDao, clock);
        UsageTrackerService usageTrackerService = new UsageTrackerService(usageSessionDao, clock);
        EnforcementService enforcementService = new EnforcementService(
                processTerminator, violationDao, notificationService, clock
        );
        ReportService reportService = new ReportService(ruleService, usageSessionDao, violationDao, clock);

        if (printReportOnly) {
            System.out.println(reportService.exportMarkdown(reportService.generateCurrentWeekReport()));
            return;
        }

        MonitorCoordinator coordinator = new MonitorCoordinator(
                ruleService, usageTrackerService, enforcementService, processScanner, pollSeconds
        );

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log.info("Shutting down KillSwitch monitor...");
            coordinator.stop();
        }, "killswitch-shutdown"));

        coordinator.start();

        if (headless) {
            log.info("KillSwitch running in headless mode (db={}, pollSeconds={})", dbPath, pollSeconds);
            new CountDownLatch(1).await();
            return;
        }

        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
            }

            AtomicReference<MainFrame> frameRef = new AtomicReference<>();
            AtomicReference<TrayManager> trayRef = new AtomicReference<>();

            Runnable exitAction = () -> {
                coordinator.stop();
                TrayManager tm = trayRef.get();
                if (tm != null) {
                    tm.uninstall();
                }
                MainFrame frame = frameRef.get();
                if (frame != null) {
                    frame.dispose();
                }
                System.exit(0);
            };

            TrayManager trayManager = new TrayManager(
                    () -> {
                        MainFrame frame = frameRef.get();
                        if (frame != null) {
                            frame.setVisible(true);
                            frame.setState(java.awt.Frame.NORMAL);
                            frame.toFront();
                        }
                    },
                    () -> {
                        MainFrame frame = frameRef.get();
                        if (frame != null) {
                            frame.togglePause();
                        }
                    },
                    exitAction
            );
            trayManager.install();
            trayRef.set(trayManager);
            notificationService.setTrayManager(trayManager);

            MainFrame frame = new MainFrame(
                    ruleService,
                    reportService,
                    violationDao,
                    processScanner,
                    processTerminator,
                    installedAppDiscovery,
                    coordinator,
                    notificationService,
                    trayManager,
                    exitAction
            );
            frameRef.set(frame);
            frame.setVisible(true);
        });
    }
}
