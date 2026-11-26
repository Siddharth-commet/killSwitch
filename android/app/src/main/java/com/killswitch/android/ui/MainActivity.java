package com.killswitch.android.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.killswitch.android.R;
import com.killswitch.android.data.dao.ApplicationDao;
import com.killswitch.android.data.dao.RuleDao;
import com.killswitch.android.data.dao.UsageSessionDao;
import com.killswitch.android.data.dao.ViolationDao;
import com.killswitch.android.data.db.KillSwitchDbHelper;
import com.killswitch.android.data.model.AppState;
import com.killswitch.android.data.model.AppStatus;
import com.killswitch.android.data.model.WeeklyReport;
import com.killswitch.android.service.AppUsageStatsScanner;
import com.killswitch.android.service.DurationFormatter;
import com.killswitch.android.service.KillSwitchAccessibilityService;
import com.killswitch.android.service.KillSwitchController;
import com.killswitch.android.service.MonitorForegroundService;
import com.killswitch.android.service.ReportService;
import com.killswitch.android.service.RuleService;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Main Android dashboard hosting:
 * - The Master Self Kill Switch for the KillSwitch app itself,
 * - Watchlist with live budget progress & installed-app picker,
 * - Weekly Usage Report with Share/Export,
 * - Violations Log.
 */
public class MainActivity extends AppCompatActivity
        implements MonitorForegroundService.StatusListener, KillSwitchController.StateListener {

    private static final int REQ_POST_NOTIFICATIONS = 101;

    private RuleService ruleService;
    private UsageSessionDao usageSessionDao;
    private ViolationDao violationDao;
    private ReportService reportService;

    private TextView selfKillSwitchTitle;
    private TextView selfKillSwitchSubtitle;
    private MaterialSwitch selfKillSwitchToggle;
    private View permissionsBanner;
    private Button btnGrantUsage;
    private Button btnGrantOverlay;
    private Button btnGrantNotifications;
    private Button btnEnableAccessibility;

    private View panelWatchlist;
    private View panelReport;
    private View panelViolations;
    private FloatingActionButton fabAddApp;

    private TextView tvEmptyWatchlist;
    private TextView tvReportHeader;
    private TextView tvEmptyViolations;

    private WatchlistAdapter watchlistAdapter;
    private WeeklyReportAdapter weeklyReportAdapter;
    private ViolationsAdapter violationsAdapter;

    private boolean updatingSwitchUi;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Clock clock = Clock.systemDefaultZone();
        KillSwitchDbHelper db = KillSwitchDbHelper.getInstance(this);
        ApplicationDao appDao = new ApplicationDao(db);
        RuleDao ruleDao = new RuleDao(db);
        usageSessionDao = new UsageSessionDao(db);
        violationDao = new ViolationDao(db);
        ruleService = new RuleService(appDao, ruleDao, clock);
        reportService = new ReportService(ruleService, usageSessionDao, violationDao, clock);

        bindViews();
        setupNavigation();
        setupPermissionsButtons();
        setupSelfKillSwitch();

        if (KillSwitchController.isArmed(this)) {
            KillSwitchController.armAndStart(this);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        MonitorForegroundService.addStatusListener(this);
        KillSwitchController.addListener(this);
        updateSelfKillSwitchUi(KillSwitchController.isArmed(this));
        updatePermissionsBanner();
        refreshAllPanels();
    }

    @Override
    protected void onPause() {
        MonitorForegroundService.removeStatusListener(this);
        KillSwitchController.removeListener(this);
        super.onPause();
    }

    private void bindViews() {
        selfKillSwitchTitle = findViewById(R.id.selfKillSwitchTitle);
        selfKillSwitchSubtitle = findViewById(R.id.selfKillSwitchSubtitle);
        selfKillSwitchToggle = findViewById(R.id.selfKillSwitchToggle);
        Button btnKillAppNow = findViewById(R.id.btnKillAppNow);
        btnKillAppNow.setOnClickListener(v -> confirmAndTriggerSelfKillSwitch());

        permissionsBanner = findViewById(R.id.permissionsBanner);
        btnGrantUsage = findViewById(R.id.btnGrantUsage);
        btnGrantOverlay = findViewById(R.id.btnGrantOverlay);
        btnGrantNotifications = findViewById(R.id.btnGrantNotifications);
        btnEnableAccessibility = findViewById(R.id.btnEnableAccessibility);

        panelWatchlist = findViewById(R.id.panelWatchlist);
        panelReport = findViewById(R.id.panelReport);
        panelViolations = findViewById(R.id.panelViolations);
        fabAddApp = findViewById(R.id.fabAddApp);
        fabAddApp.setOnClickListener(v -> startActivity(new Intent(this, InstalledAppsActivity.class)));

        tvEmptyWatchlist = findViewById(R.id.tvEmptyWatchlist);
        tvReportHeader = findViewById(R.id.tvReportHeader);
        tvEmptyViolations = findViewById(R.id.tvEmptyViolations);

        RecyclerView rvWatchlist = findViewById(R.id.rvWatchlist);
        rvWatchlist.setLayoutManager(new LinearLayoutManager(this));
        watchlistAdapter = new WatchlistAdapter(new WatchlistAdapter.Listener() {
            @Override
            public void onToggleEnabled(AppStatus status) {
                ruleService.setRuleEnabled(status.app().id(), !status.rule().enabled());
                refreshWatchlist();
            }

            @Override
            public void onEdit(AppStatus status) {
                RuleEditorDialog.showEdit(MainActivity.this, ruleService, status, MainActivity.this::refreshAllPanels);
            }

            @Override
            public void onDelete(AppStatus status) {
                new MaterialAlertDialogBuilder(MainActivity.this)
                        .setTitle("Remove from Watchlist")
                        .setMessage("Delete " + status.app().displayName() + " and its history?")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete", (d, w) -> {
                            ruleService.deleteApplication(status.app().id());
                            refreshAllPanels();
                        })
                        .show();
            }
        });
        rvWatchlist.setAdapter(watchlistAdapter);

        RecyclerView rvWeekly = findViewById(R.id.rvWeeklyReport);
        rvWeekly.setLayoutManager(new LinearLayoutManager(this));
        weeklyReportAdapter = new WeeklyReportAdapter();
        rvWeekly.setAdapter(weeklyReportAdapter);

        findViewById(R.id.btnExportReport).setOnClickListener(v -> shareWeeklyReport());

        RecyclerView rvViolations = findViewById(R.id.rvViolations);
        rvViolations.setLayoutManager(new LinearLayoutManager(this));
        violationsAdapter = new ViolationsAdapter();
        rvViolations.setAdapter(violationsAdapter);
    }

    private void setupNavigation() {
        BottomNavigationView bottomNav = findViewById(R.id.bottomNav);
        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            panelWatchlist.setVisibility(id == R.id.nav_watchlist ? View.VISIBLE : View.GONE);
            panelReport.setVisibility(id == R.id.nav_report ? View.VISIBLE : View.GONE);
            panelViolations.setVisibility(id == R.id.nav_violations ? View.VISIBLE : View.GONE);
            fabAddApp.setVisibility(id == R.id.nav_watchlist ? View.VISIBLE : View.GONE);

            if (id == R.id.nav_watchlist) {
                refreshWatchlist();
            } else if (id == R.id.nav_report) {
                refreshWeeklyReport();
            } else if (id == R.id.nav_violations) {
                refreshViolations();
            }
            return true;
        });
    }

    private void setupSelfKillSwitch() {
        selfKillSwitchToggle.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingSwitchUi) {
                return;
            }
            if (isChecked) {
                KillSwitchController.armAndStart(this);
                Toast.makeText(this, "KillSwitch background protection armed.", Toast.LENGTH_SHORT).show();
            } else {
                KillSwitchController.engageSelfKillSwitch(this, false);
                Toast.makeText(this, "KillSwitch disarmed. Background service stopped.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void confirmAndTriggerSelfKillSwitch() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Engage Self Kill Switch?")
                .setMessage("This stops the background monitoring service, disables auto-restart on boot, closes active sessions, and exits the KillSwitch app completely.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Shut Down App", (d, w) -> {
                    finishAffinity();
                    KillSwitchController.engageSelfKillSwitch(this, true);
                })
                .show();
    }

    private void setupPermissionsButtons() {
        btnGrantUsage.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        btnGrantOverlay.setOnClickListener(v -> {
            Intent intent = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())
            );
            startActivity(intent);
        });
        btnGrantNotifications.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ActivityCompat.requestPermissions(
                        this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        REQ_POST_NOTIFICATIONS
                );
            }
        });
        btnEnableAccessibility.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
    }

    private void updatePermissionsBanner() {
        boolean hasUsage = AppUsageStatsScanner.hasUsageStatsPermission(this);
        boolean hasOverlay = Settings.canDrawOverlays(this);
        boolean hasNotif = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
        boolean hasAcc = KillSwitchAccessibilityService.getActiveInstance() != null;

        btnGrantUsage.setVisibility(hasUsage ? View.GONE : View.VISIBLE);
        btnGrantOverlay.setVisibility(hasOverlay ? View.GONE : View.VISIBLE);
        btnGrantNotifications.setVisibility(hasNotif ? View.GONE : View.VISIBLE);
        btnEnableAccessibility.setVisibility(hasAcc ? View.GONE : View.VISIBLE);

        permissionsBanner.setVisibility((hasUsage && hasOverlay && hasNotif) ? View.GONE : View.VISIBLE);
    }

    private void updateSelfKillSwitchUi(boolean armed) {
        updatingSwitchUi = true;
        selfKillSwitchToggle.setChecked(armed);
        updatingSwitchUi = false;

        if (armed) {
            selfKillSwitchTitle.setText("KillSwitch Protection: ARMED");
            selfKillSwitchTitle.setTextColor(ContextCompat.getColor(this, R.color.ks_green));
            selfKillSwitchSubtitle.setText("Running persistently in background. Flip switch or tap below to shut down.");
        } else {
            selfKillSwitchTitle.setText("KillSwitch Protection: KILLED / DISARMED");
            selfKillSwitchTitle.setTextColor(ContextCompat.getColor(this, R.color.ks_red));
            selfKillSwitchSubtitle.setText("Self Kill Switch engaged. Background monitoring & boot auto-start are OFF.");
        }
    }

    private void refreshAllPanels() {
        refreshWatchlist();
        refreshWeeklyReport();
        refreshViolations();
    }

    private void refreshWatchlist() {
        List<AppStatus> live = MonitorForegroundService.getLatestStatuses();
        if (KillSwitchController.isArmed(this) && !live.isEmpty()) {
            displayWatchlist(live);
            return;
        }
        Map<Long, Long> todayUsage = usageSessionDao.sumDurationByAppOnDate(java.time.LocalDate.now());
        List<AppStatus> computed = new ArrayList<>();
        for (RuleService.AppWithRule entry : ruleService.listAppsWithRules()) {
            long used = todayUsage.getOrDefault(entry.app().id(), 0L);
            long budget = entry.rule().dailyBudgetSeconds();
            long remaining = Math.max(0L, budget - used);
            double pct = Math.min(100.0, (used * 100.0) / budget);
            AppState state = !entry.rule().enabled()
                    ? AppState.DISABLED
                    : (used >= budget ? AppState.EXHAUSTED : AppState.IDLE);
            computed.add(new AppStatus(entry.app(), entry.rule(), used, remaining, pct, state));
        }
        displayWatchlist(computed);
    }

    private void displayWatchlist(List<AppStatus> list) {
        watchlistAdapter.submitList(list);
        tvEmptyWatchlist.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void refreshWeeklyReport() {
        WeeklyReport report = reportService.generateCurrentWeekReport();
        tvReportHeader.setText(
                report.startDate() + " to " + report.endDate()
                        + "  |  Total: " + DurationFormatter.formatSeconds(report.totalUsedSeconds())
                        + "  |  Enforcements: " + report.totalViolations()
        );
        weeklyReportAdapter.submitList(report.appSummaries());
    }

    private void shareWeeklyReport() {
        WeeklyReport report = reportService.generateCurrentWeekReport();
        String text = reportService.exportMarkdown(report);
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_SUBJECT, "KillSwitch Weekly Usage Report (" + report.endDate() + ")");
        share.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(share, "Share Weekly Report"));
    }

    private void refreshViolations() {
        Map<Long, String> names = new HashMap<>();
        for (RuleService.AppWithRule entry : ruleService.listAppsWithRules()) {
            names.put(entry.app().id(), entry.app().displayName());
        }
        var rows = violationDao.findRecent(100);
        violationsAdapter.submitData(rows, names);
        tvEmptyViolations.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onStatusesUpdated(List<AppStatus> statuses) {
        runOnUiThread(() -> displayWatchlist(statuses));
    }

    @Override
    public void onArmedStateChanged(boolean armed) {
        runOnUiThread(() -> updateSelfKillSwitchUi(armed));
    }
}
