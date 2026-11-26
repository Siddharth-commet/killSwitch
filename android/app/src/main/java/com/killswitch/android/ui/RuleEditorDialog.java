package com.killswitch.android.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.killswitch.android.R;
import com.killswitch.android.data.model.AppStatus;
import com.killswitch.android.service.RuleService;

/**
 * Dialog to create or edit a daily budget rule for a selected Android application.
 */
public final class RuleEditorDialog {
    private RuleEditorDialog() {
    }

    public static void showCreate(
            Context context,
            RuleService ruleService,
            String defaultDisplayName,
            String packageName,
            Runnable onSaved
    ) {
        showInternal(context, ruleService, null, defaultDisplayName, packageName, onSaved);
    }

    public static void showEdit(
            Context context,
            RuleService ruleService,
            AppStatus existing,
            Runnable onSaved
    ) {
        showInternal(context, ruleService, existing, existing.app().displayName(), existing.app().packageName(), onSaved);
    }

    private static void showInternal(
            Context context,
            RuleService ruleService,
            AppStatus existing,
            String defaultDisplayName,
            String packageName,
            Runnable onSaved
    ) {
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_rule_editor, null);
        TextView tvTitle = view.findViewById(R.id.tvDialogAppTitle);
        EditText etName = view.findViewById(R.id.etDisplayName);
        EditText etBudget = view.findViewById(R.id.etBudgetMinutes);
        EditText etWarn = view.findViewById(R.id.etWarnMinutes);
        MaterialSwitch switchEnabled = view.findViewById(R.id.switchRuleEnabled);

        tvTitle.setText("Package: " + packageName);
        etName.setText(defaultDisplayName);

        if (existing != null) {
            etBudget.setText(String.valueOf(Math.max(1L, existing.rule().dailyBudgetSeconds() / 60L)));
            etWarn.setText(String.valueOf(existing.rule().warnThresholdSeconds() / 60L));
            switchEnabled.setChecked(existing.rule().enabled());
        }

        new MaterialAlertDialogBuilder(context)
                .setTitle(existing == null ? "Add to Watchlist" : "Edit Time Budget")
                .setView(view)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> {
                    try {
                        String name = etName.getText().toString().trim();
                        long budgetMin = Long.parseLong(etBudget.getText().toString().trim());
                        long warnMin = Long.parseLong(etWarn.getText().toString().trim());
                        boolean enabled = switchEnabled.isChecked();

                        if (existing == null) {
                            ruleService.createAppWithRule(name, packageName, budgetMin * 60L, warnMin * 60L, enabled);
                        } else {
                            ruleService.updateAppRule(existing.app().id(), name, budgetMin * 60L, warnMin * 60L, enabled);
                        }
                        if (onSaved != null) {
                            onSaved.run();
                        }
                    } catch (RuntimeException ex) {
                        Toast.makeText(context, ex.getMessage(), Toast.LENGTH_LONG).show();
                    }
                })
                .show();
    }
}
