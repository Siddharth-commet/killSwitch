package com.killswitch.android.ui;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.MaterialToolbar;
import com.killswitch.android.R;
import com.killswitch.android.data.dao.ApplicationDao;
import com.killswitch.android.data.dao.RuleDao;
import com.killswitch.android.data.db.KillSwitchDbHelper;
import com.killswitch.android.data.model.InstalledAndroidApp;
import com.killswitch.android.service.InstalledAppsProvider;
import com.killswitch.android.service.RuleService;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executors;

/**
 * Lets the user browse installed Android apps via PackageManager and add them to the watchlist.
 */
public class InstalledAppsActivity extends AppCompatActivity {
    private RuleService ruleService;
    private InstalledAppsAdapter adapter;
    private ProgressBar progressLoading;
    private TextView tvEmpty;
    private EditText etSearch;

    private List<InstalledAndroidApp> allApps = List.of();
    private Set<String> watchedPackages = Set.of();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_installed_apps);

        MaterialToolbar toolbar = findViewById(R.id.toolbarInstalled);
        toolbar.setNavigationOnClickListener(v -> finish());

        KillSwitchDbHelper db = KillSwitchDbHelper.getInstance(this);
        ruleService = new RuleService(new ApplicationDao(db), new RuleDao(db), Clock.systemDefaultZone());

        progressLoading = findViewById(R.id.progressLoading);
        tvEmpty = findViewById(R.id.tvEmptyInstalled);
        etSearch = findViewById(R.id.etSearchApps);

        RecyclerView rv = findViewById(R.id.rvInstalledApps);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new InstalledAppsAdapter(this::onAppSelected);
        rv.setAdapter(adapter);

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                applyFilter();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        loadInstalledApps();
    }

    private void loadInstalledApps() {
        progressLoading.setVisibility(View.VISIBLE);
        Executors.newSingleThreadExecutor().execute(() -> {
            InstalledAppsProvider provider = new InstalledAppsProvider(this);
            List<InstalledAndroidApp> discovered = provider.loadInstalledLaunchableApps();
            Set<String> watched = new HashSet<>();
            for (RuleService.AppWithRule entry : ruleService.listAppsWithRules()) {
                watched.add(entry.app().packageName());
            }
            runOnUiThread(() -> {
                allApps = discovered;
                watchedPackages = watched;
                progressLoading.setVisibility(View.GONE);
                applyFilter();
            });
        });
    }

    private void applyFilter() {
        String q = etSearch.getText() != null ? etSearch.getText().toString().trim().toLowerCase(Locale.ROOT) : "";
        List<InstalledAndroidApp> filtered = new ArrayList<>();
        for (InstalledAndroidApp app : allApps) {
            if (q.isEmpty()
                    || app.displayName().toLowerCase(Locale.ROOT).contains(q)
                    || app.packageName().toLowerCase(Locale.ROOT).contains(q)) {
                filtered.add(app);
            }
        }
        adapter.submitList(filtered, watchedPackages);
        tvEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void onAppSelected(InstalledAndroidApp app) {
        if (watchedPackages.contains(app.packageName())) {
            Toast.makeText(this, app.displayName() + " is already in your watchlist.", Toast.LENGTH_SHORT).show();
            return;
        }
        RuleEditorDialog.showCreate(this, ruleService, app.displayName(), app.packageName(), () -> {
            Toast.makeText(this, "Added " + app.displayName() + " to watchlist", Toast.LENGTH_SHORT).show();
            finish();
        });
    }
}
