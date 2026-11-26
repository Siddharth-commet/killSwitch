package com.killswitch.ui;

import com.killswitch.dao.ViolationDao;
import com.killswitch.model.AppState;
import com.killswitch.model.Application;
import com.killswitch.model.ApplicationStatus;
import com.killswitch.model.Violation;
import com.killswitch.model.ViolationAction;
import com.killswitch.model.WeeklyAppSummary;
import com.killswitch.model.WeeklyReport;
import com.killswitch.process.InstalledApp;
import com.killswitch.process.InstalledAppDiscovery;
import com.killswitch.process.ProcessScanner;
import com.killswitch.process.ProcessTerminator;
import com.killswitch.process.TerminationResult;
import com.killswitch.service.DurationFormatter;
import com.killswitch.service.MonitorCoordinator;
import com.killswitch.service.ReportService;
import com.killswitch.service.RuleService;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Main Swing desktop window for KillSwitch: Live Monitor, Weekly Usage Report, and Violations Log.
 */
public class MainFrame extends JFrame implements MonitorCoordinator.Listener, DesktopNotificationService.AlertListener {
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter SHORT_DAY_FMT = DateTimeFormatter.ofPattern("EEE MM/dd");

    private final RuleService ruleService;
    private final ReportService reportService;
    private final ViolationDao violationDao;
    private final ProcessScanner processScanner;
    private final ProcessTerminator processTerminator;
    private final InstalledAppDiscovery installedAppDiscovery;
    private final MonitorCoordinator coordinator;
    private final TrayManager trayManager;
    private final Runnable onExitCallback;
    private List<InstalledApp> installedAppsCache;

    private final JLabel statusBadge = new JLabel("MONITORING ACTIVE");
    private final JButton pauseResumeBtn = new JButton("Pause");
    private final JLabel alertBanner = new JLabel("Ready — tracking running processes via Java ProcessHandle API.");

    private final MonitorTableModel monitorTableModel = new MonitorTableModel();
    private final JTable monitorTable = new JTable(monitorTableModel);

    private LocalDate reportEndDate = LocalDate.now();
    private WeeklyReport currentReport;
    private final JLabel reportRangeLabel = new JLabel();
    private final JLabel kpiTotalTimeLabel = new JLabel("0s");
    private final JLabel kpiAppsOverBudgetLabel = new JLabel("0");
    private final JLabel kpiViolationsLabel = new JLabel("0");
    private final WeeklySummaryTableModel weeklySummaryModel = new WeeklySummaryTableModel();
    private final DailyMatrixTableModel dailyMatrixModel = new DailyMatrixTableModel();

    private final JComboBox<AppFilterItem> violationFilterCombo = new JComboBox<>();
    private final ViolationTableModel violationTableModel = new ViolationTableModel();

    private boolean trayHintShown;

    public MainFrame(
            RuleService ruleService,
            ReportService reportService,
            ViolationDao violationDao,
            ProcessScanner processScanner,
            ProcessTerminator processTerminator,
            InstalledAppDiscovery installedAppDiscovery,
            MonitorCoordinator coordinator,
            DesktopNotificationService notificationService,
            TrayManager trayManager,
            Runnable onExitCallback
    ) {
        super("KillSwitch — Application Time Budget & Enforcement");
        this.ruleService = ruleService;
        this.reportService = reportService;
        this.violationDao = violationDao;
        this.processScanner = processScanner;
        this.processTerminator = processTerminator;
        this.installedAppDiscovery = installedAppDiscovery;
        this.coordinator = coordinator;
        this.trayManager = trayManager;
        this.onExitCallback = onExitCallback;

        setIconImage(TrayManager.createAppIcon(64));
        setSize(1080, 700);
        setMinimumSize(new Dimension(900, 560));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(trayManager.isInstalled() ? HIDE_ON_CLOSE : DO_NOTHING_ON_CLOSE);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (trayManager.isInstalled()) {
                    setVisible(false);
                    if (!trayHintShown) {
                        trayHintShown = true;
                        trayManager.displayMessage(
                                "KillSwitch Still Running",
                                "Monitoring continues in the system tray. Right-click the tray icon to Exit.",
                                java.awt.TrayIcon.MessageType.INFO
                        );
                    }
                } else {
                    onExitCallback.run();
                }
            }
        });

        setLayout(new BorderLayout(0, 0));
        add(buildHeader(), BorderLayout.NORTH);
        add(buildTabs(), BorderLayout.CENTER);

        coordinator.addListener(this);
        notificationService.addAlertListener(this);

        refreshViolationsTab();
        refreshWeeklyReport();
        onStatusesUpdated(coordinator.getLatestStatuses());
    }

    private JPanel buildHeader() {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(215, 220, 228)));

        JPanel topRow = new JPanel(new BorderLayout(12, 0));
        topRow.setBackground(new Color(24, 34, 53));
        topRow.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));

        JPanel titleBox = new JPanel();
        titleBox.setOpaque(false);
        titleBox.setLayout(new BoxLayout(titleBox, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("KillSwitch");
        title.setForeground(Color.WHITE);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));
        JLabel subtitle = new JLabel("Daily Application Time Budgets & Automatic Process Enforcement");
        subtitle.setForeground(new Color(185, 198, 218));
        subtitle.setFont(subtitle.getFont().deriveFont(12f));
        titleBox.add(title);
        titleBox.add(subtitle);
        topRow.add(titleBox, BorderLayout.WEST);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 2));
        controls.setOpaque(false);

        statusBadge.setOpaque(true);
        statusBadge.setBackground(new Color(25, 135, 84));
        statusBadge.setForeground(Color.WHITE);
        statusBadge.setFont(statusBadge.getFont().deriveFont(Font.BOLD, 11f));
        statusBadge.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));

        pauseResumeBtn.addActionListener(e -> togglePause());
        JButton scanNowBtn = new JButton("Scan Now");
        scanNowBtn.addActionListener(e -> new Thread(coordinator::tick, "killswitch-manual-scan").start());
        JButton exitBtn = new JButton("Exit App");
        exitBtn.addActionListener(e -> onExitCallback.run());

        controls.add(statusBadge);
        controls.add(pauseResumeBtn);
        controls.add(scanNowBtn);
        controls.add(exitBtn);
        topRow.add(controls, BorderLayout.EAST);

        alertBanner.setOpaque(true);
        alertBanner.setBackground(new Color(243, 246, 250));
        alertBanner.setForeground(new Color(55, 65, 81));
        alertBanner.setBorder(BorderFactory.createEmptyBorder(6, 16, 6, 16));
        alertBanner.setFont(alertBanner.getFont().deriveFont(12f));

        wrapper.add(topRow, BorderLayout.CENTER);
        wrapper.add(alertBanner, BorderLayout.SOUTH);
        return wrapper;
    }

    private JTabbedPane buildTabs() {
        JTabbedPane tabs = new JTabbedPane();
        tabs.setBorder(BorderFactory.createEmptyBorder(8, 10, 10, 10));
        tabs.addTab("Live Monitor & Rules", buildMonitorPanel());
        tabs.addTab("Weekly Usage Report", buildReportPanel());
        tabs.addTab("Violations Log", buildViolationsPanel());
        tabs.addChangeListener(e -> {
            int idx = tabs.getSelectedIndex();
            if (idx == 1) {
                refreshWeeklyReport();
            } else if (idx == 2) {
                refreshViolationsTab();
            }
        });
        return tabs;
    }

    private JPanel buildMonitorPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 4, 4, 4));

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        JButton addInstalledBtn = new JButton("+ Add Installed App...");
        JButton addBtn = new JButton("+ Add Custom Rule");
        JButton editBtn = new JButton("Edit Selected");
        JButton toggleBtn = new JButton("Enable / Disable");
        JButton deleteBtn = new JButton("Delete");
        JButton closeNowBtn = new JButton("Close Process Now");

        addInstalledBtn.addActionListener(e -> onAddFromInstalledApps());
        addBtn.addActionListener(e -> onAddRule());
        editBtn.addActionListener(e -> onEditSelectedRule());
        toggleBtn.addActionListener(e -> onToggleSelectedRule());
        deleteBtn.addActionListener(e -> onDeleteSelectedRule());
        closeNowBtn.addActionListener(e -> onManualTerminateSelected());

        toolbar.add(addInstalledBtn);
        toolbar.add(addBtn);
        toolbar.add(editBtn);
        toolbar.add(toggleBtn);
        toolbar.add(deleteBtn);
        toolbar.add(Box.createHorizontalStrut(12));
        toolbar.add(closeNowBtn);

        monitorTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        monitorTable.setRowHeight(28);
        monitorTable.getColumnModel().getColumn(0).setPreferredWidth(160);
        monitorTable.getColumnModel().getColumn(1).setPreferredWidth(140);
        monitorTable.getColumnModel().getColumn(2).setPreferredWidth(100);
        monitorTable.getColumnModel().getColumn(3).setPreferredWidth(170);
        monitorTable.getColumnModel().getColumn(4).setPreferredWidth(190);
        monitorTable.getColumnModel().getColumn(5).setPreferredWidth(110);
        monitorTable.getColumnModel().getColumn(6).setPreferredWidth(110);

        monitorTable.getColumnModel().getColumn(2).setCellRenderer(new AppStateCellRenderer());
        monitorTable.getColumnModel().getColumn(4).setCellRenderer(new BudgetProgressCellRenderer());

        panel.add(toolbar, BorderLayout.NORTH);
        panel.add(new JScrollPane(monitorTable), BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildReportPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 4, 4, 4));

        JPanel controls = new JPanel(new BorderLayout(8, 4));
        JPanel navLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        JButton prevWeekBtn = new JButton("< Previous 7 Days");
        JButton thisWeekBtn = new JButton("Current Week");
        JButton nextWeekBtn = new JButton("Next 7 Days >");
        JButton refreshBtn = new JButton("Refresh");

        prevWeekBtn.addActionListener(e -> {
            reportEndDate = reportEndDate.minusDays(7);
            refreshWeeklyReport();
        });
        thisWeekBtn.addActionListener(e -> {
            reportEndDate = LocalDate.now();
            refreshWeeklyReport();
        });
        nextWeekBtn.addActionListener(e -> {
            LocalDate candidate = reportEndDate.plusDays(7);
            LocalDate today = LocalDate.now();
            reportEndDate = candidate.isAfter(today) ? today : candidate;
            refreshWeeklyReport();
        });
        refreshBtn.addActionListener(e -> refreshWeeklyReport());

        reportRangeLabel.setFont(reportRangeLabel.getFont().deriveFont(Font.BOLD, 13f));
        navLeft.add(prevWeekBtn);
        navLeft.add(thisWeekBtn);
        navLeft.add(nextWeekBtn);
        navLeft.add(refreshBtn);
        navLeft.add(Box.createHorizontalStrut(8));
        navLeft.add(reportRangeLabel);

        JPanel exportRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        JButton exportCsvBtn = new JButton("Export CSV...");
        JButton exportMdBtn = new JButton("Export Markdown...");
        exportCsvBtn.addActionListener(e -> exportReport(true));
        exportMdBtn.addActionListener(e -> exportReport(false));
        exportRight.add(exportCsvBtn);
        exportRight.add(exportMdBtn);

        controls.add(navLeft, BorderLayout.WEST);
        controls.add(exportRight, BorderLayout.EAST);

        JPanel kpiStrip = new JPanel(new GridLayout(1, 3, 12, 0));
        kpiStrip.setBorder(BorderFactory.createEmptyBorder(4, 4, 8, 4));
        kpiStrip.add(createKpiCard("Total Tracked Time (7d)", kpiTotalTimeLabel));
        kpiStrip.add(createKpiCard("Apps With Days Over Budget", kpiAppsOverBudgetLabel));
        kpiStrip.add(createKpiCard("Total Enforcement Violations", kpiViolationsLabel));

        JPanel topSection = new JPanel(new BorderLayout());
        topSection.add(controls, BorderLayout.NORTH);
        topSection.add(kpiStrip, BorderLayout.SOUTH);

        JTable summaryTable = new JTable(weeklySummaryModel);
        summaryTable.setRowHeight(24);

        JTable dailyTable = new JTable(dailyMatrixModel);
        dailyTable.setRowHeight(24);

        JPanel summaryBox = new JPanel(new BorderLayout(4, 4));
        summaryBox.add(new JLabel("Per-Application Weekly Summary"), BorderLayout.NORTH);
        summaryBox.add(new JScrollPane(summaryTable), BorderLayout.CENTER);

        JPanel dailyBox = new JPanel(new BorderLayout(4, 4));
        dailyBox.add(new JLabel("Daily Usage Breakdown (7-Day Matrix)"), BorderLayout.NORTH);
        dailyBox.add(new JScrollPane(dailyTable), BorderLayout.CENTER);

        JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, summaryBox, dailyBox);
        splitPane.setResizeWeight(0.5);

        panel.add(topSection, BorderLayout.NORTH);
        panel.add(splitPane, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildViolationsPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 4, 4, 4));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        top.add(new JLabel("Filter by Application:"));
        violationFilterCombo.addActionListener(e -> loadViolationsTable());
        top.add(violationFilterCombo);
        JButton refreshBtn = new JButton("Refresh");
        refreshBtn.addActionListener(e -> refreshViolationsTab());
        top.add(refreshBtn);

        JTable violationsTable = new JTable(violationTableModel);
        violationsTable.setRowHeight(24);
        violationsTable.getColumnModel().getColumn(0).setPreferredWidth(145);
        violationsTable.getColumnModel().getColumn(1).setPreferredWidth(140);
        violationsTable.getColumnModel().getColumn(2).setPreferredWidth(155);
        violationsTable.getColumnModel().getColumn(3).setPreferredWidth(90);
        violationsTable.getColumnModel().getColumn(4).setPreferredWidth(90);
        violationsTable.getColumnModel().getColumn(5).setPreferredWidth(70);
        violationsTable.getColumnModel().getColumn(6).setPreferredWidth(300);
        violationsTable.getColumnModel().getColumn(2).setCellRenderer(new ViolationActionRenderer());

        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(violationsTable), BorderLayout.CENTER);
        return panel;
    }

    private static JPanel createKpiCard(String caption, JLabel valueLabel) {
        JPanel card = new JPanel(new BorderLayout(4, 4));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(220, 224, 230)),
                BorderFactory.createEmptyBorder(10, 14, 10, 14)
        ));
        JLabel cap = new JLabel(caption);
        cap.setForeground(new Color(100, 110, 125));
        cap.setFont(cap.getFont().deriveFont(11.5f));
        valueLabel.setFont(valueLabel.getFont().deriveFont(Font.BOLD, 18f));
        valueLabel.setForeground(new Color(24, 34, 53));
        card.add(cap, BorderLayout.NORTH);
        card.add(valueLabel, BorderLayout.CENTER);
        return card;
    }

    public void togglePause() {
        boolean next = !coordinator.isPaused();
        coordinator.setPaused(next);
        trayManager.updatePausedState(next);
    }

    private void onAddFromInstalledApps() {
        InstalledAppsDialog picker = new InstalledAppsDialog(
                this, installedAppDiscovery, ruleService, installedAppsCache
        );
        InstalledApp picked = picker.showAndGetSelection();
        if (!picker.getDiscoveredApps().isEmpty()) {
            installedAppsCache = picker.getDiscoveredApps();
        }
        if (picked == null) {
            return;
        }
        AppRuleDialog dialog = new AppRuleDialog(
                this,
                ruleService,
                processScanner,
                installedAppDiscovery,
                () -> installedAppsCache,
                cache -> installedAppsCache = cache,
                null,
                picked
        );
        if (dialog.showAndSave()) {
            coordinator.refreshStatusesOnly();
            refreshWeeklyReport();
            refreshViolationsTab();
        }
    }

    private void onAddRule() {
        AppRuleDialog dialog = new AppRuleDialog(
                this,
                ruleService,
                processScanner,
                installedAppDiscovery,
                () -> installedAppsCache,
                cache -> installedAppsCache = cache,
                null,
                null
        );
        if (dialog.showAndSave()) {
            coordinator.refreshStatusesOnly();
            refreshWeeklyReport();
            refreshViolationsTab();
        }
    }

    private void onEditSelectedRule() {
        ApplicationStatus selected = getSelectedStatus();
        if (selected == null) {
            JOptionPane.showMessageDialog(this, "Select an application row first.", "No Selection", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        RuleService.AppWithRule item = new RuleService.AppWithRule(selected.application(), selected.rule());
        AppRuleDialog dialog = new AppRuleDialog(
                this,
                ruleService,
                processScanner,
                installedAppDiscovery,
                () -> installedAppsCache,
                cache -> installedAppsCache = cache,
                item,
                null
        );
        if (dialog.showAndSave()) {
            coordinator.refreshStatusesOnly();
            refreshWeeklyReport();
        }
    }

    private void onToggleSelectedRule() {
        ApplicationStatus selected = getSelectedStatus();
        if (selected == null) {
            JOptionPane.showMessageDialog(this, "Select an application row first.", "No Selection", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        ruleService.setRuleEnabled(selected.application().id(), !selected.rule().enabled());
        coordinator.refreshStatusesOnly();
    }

    private void onDeleteSelectedRule() {
        ApplicationStatus selected = getSelectedStatus();
        if (selected == null) {
            JOptionPane.showMessageDialog(this, "Select an application row first.", "No Selection", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "Delete \"" + selected.application().displayName() + "\" and all its usage history?",
                "Confirm Delete",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (confirm == JOptionPane.YES_OPTION) {
            ruleService.deleteApplication(selected.application().id());
            coordinator.refreshStatusesOnly();
            refreshWeeklyReport();
            refreshViolationsTab();
        }
    }

    private void onManualTerminateSelected() {
        ApplicationStatus selected = getSelectedStatus();
        if (selected == null) {
            JOptionPane.showMessageDialog(this, "Select an application row first.", "No Selection", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        if (selected.runningPids().isEmpty()) {
            JOptionPane.showMessageDialog(this, selected.application().displayName() + " is not currently running.",
                    "Not Running", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "Close running process(es) for " + selected.application().displayName() + " " + selected.runningPids() + "?",
                "Confirm Close Process",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }
        new Thread(() -> {
            for (long pid : selected.runningPids()) {
                TerminationResult res = processTerminator.terminate(
                        pid,
                        selected.rule().gracePeriodSeconds(),
                        selected.rule().killDescendants()
                );
                SwingUtilities.invokeLater(() -> onAlert(
                        "Manual Close: " + selected.application().displayName(),
                        "PID " + pid + ": " + res.message(),
                        !res.isTerminated()
                ));
            }
            coordinator.refreshStatusesOnly();
        }, "killswitch-manual-kill").start();
    }

    private ApplicationStatus getSelectedStatus() {
        int row = monitorTable.getSelectedRow();
        return row >= 0 ? monitorTableModel.getRowAt(row) : null;
    }

    public void refreshWeeklyReport() {
        currentReport = reportService.generateWeeklyReport(reportEndDate);
        reportRangeLabel.setText(currentReport.startDate() + "  to  " + currentReport.endDate());
        kpiTotalTimeLabel.setText(DurationFormatter.formatSeconds(currentReport.totalUsedSeconds()));
        long appsOver = currentReport.appSummaries().stream().filter(s -> s.daysExceeded() > 0).count();
        kpiAppsOverBudgetLabel.setText(String.valueOf(appsOver));
        kpiViolationsLabel.setText(String.valueOf(currentReport.totalViolations()));

        weeklySummaryModel.setRows(currentReport.appSummaries());
        dailyMatrixModel.setReport(currentReport);
    }

    private void exportReport(boolean csv) {
        if (currentReport == null) {
            refreshWeeklyReport();
        }
        JFileChooser chooser = new JFileChooser();
        String ext = csv ? ".csv" : ".md";
        chooser.setSelectedFile(new java.io.File("killswitch-weekly-report-" + currentReport.endDate() + ext));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        try {
            String content = csv ? reportService.exportCsv(currentReport) : reportService.exportMarkdown(currentReport);
            Files.writeString(chooser.getSelectedFile().toPath(), content, StandardCharsets.UTF_8);
            JOptionPane.showMessageDialog(this, "Exported report to:\n" + chooser.getSelectedFile().getAbsolutePath(),
                    "Export Complete", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Failed to export report: " + ex.getMessage(),
                    "Export Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    public void refreshViolationsTab() {
        Object prevSelected = violationFilterCombo.getSelectedItem();
        Long prevId = prevSelected instanceof AppFilterItem item ? item.applicationId : null;

        DefaultComboBoxModel<AppFilterItem> model = new DefaultComboBoxModel<>();
        model.addElement(new AppFilterItem(null, "All Applications"));
        Map<Long, String> appNames = new HashMap<>();
        for (RuleService.AppWithRule entry : ruleService.listApplicationsWithRules()) {
            Application app = entry.application();
            appNames.put(app.id(), app.displayName());
            model.addElement(new AppFilterItem(app.id(), app.displayName() + " (" + app.processName() + ")"));
        }
        violationFilterCombo.setModel(model);
        if (prevId != null) {
            for (int i = 0; i < model.getSize(); i++) {
                if (prevId.equals(model.getElementAt(i).applicationId)) {
                    violationFilterCombo.setSelectedIndex(i);
                    break;
                }
            }
        }
        loadViolationsTable(appNames);
    }

    private void loadViolationsTable() {
        Map<Long, String> appNames = new HashMap<>();
        for (RuleService.AppWithRule entry : ruleService.listApplicationsWithRules()) {
            appNames.put(entry.application().id(), entry.application().displayName());
        }
        loadViolationsTable(appNames);
    }

    private void loadViolationsTable(Map<Long, String> appNames) {
        Object selected = violationFilterCombo.getSelectedItem();
        Long appId = selected instanceof AppFilterItem item ? item.applicationId : null;
        List<Violation> rows = appId == null
                ? violationDao.findRecent(200)
                : violationDao.findByApplicationId(appId, 200);
        violationTableModel.setData(rows, appNames);
    }

    @Override
    public void onStatusesUpdated(List<ApplicationStatus> statuses) {
        SwingUtilities.invokeLater(() -> {
            ApplicationStatus prevSelected = getSelectedStatus();
            Long prevAppId = prevSelected != null ? prevSelected.application().id() : null;

            monitorTableModel.setRows(statuses);
            if (prevAppId != null) {
                for (int i = 0; i < statuses.size(); i++) {
                    if (statuses.get(i).application().id().equals(prevAppId)) {
                        monitorTable.setRowSelectionInterval(i, i);
                        break;
                    }
                }
            }
        });
    }

    @Override
    public void onMonitorStateChanged(boolean paused) {
        SwingUtilities.invokeLater(() -> {
            statusBadge.setText(paused ? "PAUSED" : "MONITORING ACTIVE");
            statusBadge.setBackground(paused ? new Color(217, 119, 6) : new Color(25, 135, 84));
            pauseResumeBtn.setText(paused ? "Resume" : "Pause");
        });
    }

    @Override
    public void onAlert(String title, String message, boolean warning) {
        SwingUtilities.invokeLater(() -> {
            alertBanner.setText(title + " — " + message);
            if (warning) {
                alertBanner.setBackground(new Color(254, 243, 199));
                alertBanner.setForeground(new Color(146, 64, 14));
            } else {
                alertBanner.setBackground(new Color(243, 246, 250));
                alertBanner.setForeground(new Color(55, 65, 81));
            }
        });
    }

    private record AppFilterItem(Long applicationId, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private static class MonitorTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "Application", "Process", "Status", "Today / Budget", "Usage %", "Remaining", "Running PIDs"
        };
        private List<ApplicationStatus> rows = List.of();

        void setRows(List<ApplicationStatus> rows) {
            this.rows = rows;
            fireTableDataChanged();
        }

        ApplicationStatus getRowAt(int index) {
            return rows.get(index);
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            ApplicationStatus s = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> s.application().displayName();
                case 1 -> s.application().processName();
                case 2 -> s.state();
                case 3 -> DurationFormatter.formatSeconds(s.todayUsedSeconds())
                        + " / " + DurationFormatter.formatMinutesCompact(s.rule().dailyBudgetSeconds());
                case 4 -> s;
                case 5 -> s.rule().enabled() ? DurationFormatter.formatSeconds(s.remainingSeconds()) : "—";
                case 6 -> s.runningPids().isEmpty()
                        ? "—"
                        : s.runningPids().stream().map(String::valueOf).reduce((a, b) -> a + ", " + b).orElse("—");
                default -> "";
            };
        }
    }

    private static class AppStateCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column
        ) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            label.setHorizontalAlignment(SwingConstants.CENTER);
            label.setFont(label.getFont().deriveFont(Font.BOLD, 11.5f));
            if (value instanceof AppState state && !isSelected) {
                switch (state) {
                    case RUNNING -> {
                        label.setBackground(new Color(219, 234, 254));
                        label.setForeground(new Color(30, 64, 175));
                    }
                    case WARNING -> {
                        label.setBackground(new Color(254, 243, 199));
                        label.setForeground(new Color(180, 83, 9));
                    }
                    case EXHAUSTED -> {
                        label.setBackground(new Color(254, 226, 226));
                        label.setForeground(new Color(185, 28, 28));
                    }
                    case DISABLED -> {
                        label.setBackground(new Color(243, 244, 246));
                        label.setForeground(new Color(156, 163, 175));
                    }
                    case IDLE -> {
                        label.setBackground(new Color(241, 245, 249));
                        label.setForeground(new Color(71, 85, 105));
                    }
                }
            }
            return label;
        }
    }

    private static class BudgetProgressCellRenderer extends JProgressBar implements TableCellRenderer {
        BudgetProgressCellRenderer() {
            super(0, 100);
            setStringPainted(true);
            setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
        }

        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column
        ) {
            if (value instanceof ApplicationStatus s) {
                int pct = (int) Math.round(s.percentUsed());
                setValue(pct);
                setString(String.format("%.0f%%", s.percentUsed()));
                if (s.state() == AppState.EXHAUSTED) {
                    setForeground(new Color(220, 38, 38));
                } else if (s.state() == AppState.WARNING) {
                    setForeground(new Color(217, 119, 6));
                } else {
                    setForeground(new Color(37, 99, 235));
                }
            }
            return this;
        }
    }

    private static class WeeklySummaryTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "Application", "Process", "Daily Budget", "Weekly Total", "Daily Avg", "Days Over Budget", "Violations"
        };
        private List<WeeklyAppSummary> rows = List.of();

        void setRows(List<WeeklyAppSummary> rows) {
            this.rows = rows;
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            WeeklyAppSummary s = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> s.application().displayName();
                case 1 -> s.application().processName();
                case 2 -> DurationFormatter.formatMinutesCompact(s.rule().dailyBudgetSeconds());
                case 3 -> DurationFormatter.formatSeconds(s.totalSeconds());
                case 4 -> DurationFormatter.formatSeconds(s.averageDailySeconds());
                case 5 -> s.daysExceeded() + " / 7";
                case 6 -> s.violationCount();
                default -> "";
            };
        }
    }

    private static class DailyMatrixTableModel extends AbstractTableModel {
        private List<LocalDate> days = List.of();
        private List<WeeklyAppSummary> rows = List.of();

        void setReport(WeeklyReport report) {
            this.days = report.days();
            this.rows = report.appSummaries();
            fireTableStructureChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return 1 + days.size();
        }

        @Override
        public String getColumnName(int column) {
            if (column == 0) {
                return "Application";
            }
            return days.get(column - 1).format(SHORT_DAY_FMT);
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            WeeklyAppSummary s = rows.get(rowIndex);
            if (columnIndex == 0) {
                return s.application().displayName();
            }
            LocalDate day = days.get(columnIndex - 1);
            long secs = s.dailySeconds().getOrDefault(day, 0L);
            return secs == 0L ? "—" : DurationFormatter.formatSeconds(secs);
        }
    }

    private static class ViolationTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "Timestamp", "Application", "Action", "Used", "Budget", "PID", "Details"
        };
        private List<Violation> rows = List.of();
        private Map<Long, String> appNames = Map.of();

        void setData(List<Violation> rows, Map<Long, String> appNames) {
            this.rows = rows;
            this.appNames = appNames;
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            Violation v = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> TIME_FMT.format(v.occurredAt().atZone(ZoneId.systemDefault()));
                case 1 -> appNames.getOrDefault(v.applicationId(), "App #" + v.applicationId());
                case 2 -> v.actionTaken();
                case 3 -> DurationFormatter.formatSeconds(v.usedSeconds());
                case 4 -> DurationFormatter.formatMinutesCompact(v.budgetSeconds());
                case 5 -> v.pid() != null ? v.pid() : "—";
                case 6 -> v.details() != null ? v.details() : "";
                default -> "";
            };
        }
    }

    private static class ViolationActionRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column
        ) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            label.setFont(label.getFont().deriveFont(Font.BOLD, 11.5f));
            if (value instanceof ViolationAction action && !isSelected) {
                switch (action) {
                    case WARNED -> {
                        label.setBackground(new Color(254, 243, 199));
                        label.setForeground(new Color(180, 83, 9));
                    }
                    case GRACEFUL_TERMINATED, FORCE_TERMINATED -> {
                        label.setBackground(new Color(254, 226, 226));
                        label.setForeground(new Color(185, 28, 28));
                    }
                    case TERMINATION_FAILED -> {
                        label.setBackground(new Color(243, 232, 255));
                        label.setForeground(new Color(107, 33, 168));
                    }
                }
            }
            return label;
        }
    }
}
