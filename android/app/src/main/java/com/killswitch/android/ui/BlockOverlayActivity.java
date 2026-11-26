package com.killswitch.android.ui;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.killswitch.android.R;
import com.killswitch.android.service.DurationFormatter;

/**
 * Full-screen enforcement screen displayed when a watched Android app exhausts its daily budget.
 */
public class BlockOverlayActivity extends AppCompatActivity {
    public static final String EXTRA_APP_NAME = "extra_app_name";
    public static final String EXTRA_PACKAGE_NAME = "extra_package_name";
    public static final String EXTRA_USED_SECONDS = "extra_used_seconds";
    public static final String EXTRA_BUDGET_SECONDS = "extra_budget_seconds";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_block_overlay);

        String appName = getIntent().getStringExtra(EXTRA_APP_NAME);
        String pkg = getIntent().getStringExtra(EXTRA_PACKAGE_NAME);
        long used = getIntent().getLongExtra(EXTRA_USED_SECONDS, 0L);
        long budget = getIntent().getLongExtra(EXTRA_BUDGET_SECONDS, 0L);

        TextView tvTitle = findViewById(R.id.tvBlockedAppTitle);
        TextView tvUsage = findViewById(R.id.tvBlockedUsage);
        Button btnGoHome = findViewById(R.id.btnGoHome);

        tvTitle.setText((appName != null ? appName : "Application") + " Time Budget Exhausted");
        tvUsage.setText(
                (pkg != null ? pkg + "\n" : "")
                        + "Used " + DurationFormatter.formatSeconds(used)
                        + " of your " + DurationFormatter.formatMinutesCompact(budget) + " daily limit."
        );

        btnGoHome.setOnClickListener(v -> goHome());
    }

    private void goHome() {
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        home.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(home);
        finish();
    }
}
