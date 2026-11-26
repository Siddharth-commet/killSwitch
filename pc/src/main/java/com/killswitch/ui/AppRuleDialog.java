package com.killswitch.ui;

import com.killswitch.process.InstalledApp;
import com.killswitch.process.InstalledAppDiscovery;
import com.killswitch.process.ProcessScanner;
import com.killswitch.service.RuleService;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Dialog for creating or editing a tracked application and its daily budget rule.
 */
public class AppRuleDialog extends JDialog {
    private final JTextField displayNameField = new JTextField(24);
    private final JTextField processNameField = new JTextField(18);
    private final JTextField pathHintField = new JTextField(24);
    private final JSpinner budgetMinutesSpinner = new JSpinner(new SpinnerNumberModel(60, 1, 1440, 5));
    private final JSpinner warnMinutesSpinner = new JSpinner(new SpinnerNumberModel(10, 0, 1439, 1));
    private final JSpinner graceSecondsSpinner = new JSpinner(new SpinnerNumberModel(5, 0, 120, 1));
    private final JCheckBox killDescendantsCheck = new JCheckBox("Also terminate child/descendant processes", true);
    private final JCheckBox enabledCheck = new JCheckBox("Rule enabled", true);

    private boolean saved;

    public AppRuleDialog(
            Window owner,
            RuleService ruleService,
            ProcessScanner processScanner,
            InstalledAppDiscovery installedAppDiscovery,
            Supplier<List<InstalledApp>> cacheSupplier,
            Consumer<List<InstalledApp>> cacheUpdater,
            RuleService.AppWithRule existing,
            InstalledApp prefilledInstalledApp
    ) {
        super(owner, existing == null ? "Add Application Rule" : "Edit Application Rule", ModalityType.APPLICATION_MODAL);
        setLayout(new BorderLayout(10, 10));

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(14, 16, 8, 16));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 6, 6, 6);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        int row = 0;

        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        form.add(new JLabel("Display Name:"), gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        form.add(displayNameField, gbc);
        row++;

        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        form.add(new JLabel("Process Name:"), gbc);
        JPanel processPanel = new JPanel(new BorderLayout(6, 0));
        processPanel.add(processNameField, BorderLayout.CENTER);

        JPanel pickButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        if (installedAppDiscovery != null) {
            JButton browseInstalledBtn = new JButton("Browse Installed...");
            browseInstalledBtn.addActionListener(e -> {
                InstalledAppsDialog picker = new InstalledAppsDialog(
                        this,
                        installedAppDiscovery,
                        ruleService,
                        cacheSupplier != null ? cacheSupplier.get() : null
                );
                InstalledApp picked = picker.showAndGetSelection();
                if (cacheUpdater != null && !picker.getDiscoveredApps().isEmpty()) {
                    cacheUpdater.accept(picker.getDiscoveredApps());
                }
                if (picked != null) {
                    applyInstalledApp(picked);
                }
            });
            pickButtons.add(browseInstalledBtn);
        }

        JButton pickRunningBtn = new JButton("Pick Running...");
        pickRunningBtn.addActionListener(e -> {
            RunningProcessesDialog picker = new RunningProcessesDialog(this, processScanner, ruleService);
            RuleService.RunningProcessSummary picked = picker.showAndGetSelection();
            if (picked != null) {
                processNameField.setText(picked.executableName());
                if (displayNameField.getText().isBlank()) {
                    displayNameField.setText(deriveDisplayName(picked.executableName()));
                }
                if (picked.sampleCommand() != null) {
                    pathHintField.setText(picked.sampleCommand());
                }
            }
        });
        pickButtons.add(pickRunningBtn);
        processPanel.add(pickButtons, BorderLayout.EAST);

        gbc.gridx = 1;
        gbc.weightx = 1;
        form.add(processPanel, gbc);
        row++;

        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        form.add(new JLabel("Path Hint (optional):"), gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        form.add(pathHintField, gbc);
        row++;

        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        form.add(new JLabel("Daily Budget (minutes):"), gbc);
        JPanel budgetPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        budgetPanel.add(budgetMinutesSpinner);
        for (int preset : new int[]{15, 30, 60, 120}) {
            JButton btn = new JButton(preset >= 60 ? (preset / 60) + "h" : preset + "m");
            btn.addActionListener(e -> {
                budgetMinutesSpinner.setValue(preset);
                int currentWarn = (Integer) warnMinutesSpinner.getValue();
                if (currentWarn >= preset) {
                    warnMinutesSpinner.setValue(Math.max(1, preset / 5));
                }
            });
            budgetPanel.add(btn);
        }
        gbc.gridx = 1;
        form.add(budgetPanel, gbc);
        row++;

        gbc.gridx = 0;
        gbc.gridy = row;
        form.add(new JLabel("Warn Before Limit (minutes):"), gbc);
        gbc.gridx = 1;
        form.add(warnMinutesSpinner, gbc);
        row++;

        gbc.gridx = 0;
        gbc.gridy = row;
        form.add(new JLabel("Grace Period (seconds):"), gbc);
        gbc.gridx = 1;
        form.add(graceSecondsSpinner, gbc);
        row++;

        gbc.gridx = 1;
        gbc.gridy = row++;
        form.add(killDescendantsCheck, gbc);

        gbc.gridx = 1;
        gbc.gridy = row;
        form.add(enabledCheck, gbc);

        if (existing != null) {
            displayNameField.setText(existing.application().displayName());
            processNameField.setText(existing.application().processName());
            if (existing.application().executablePathHint() != null) {
                pathHintField.setText(existing.application().executablePathHint());
            }
            budgetMinutesSpinner.setValue((int) Math.max(1, existing.rule().dailyBudgetSeconds() / 60));
            warnMinutesSpinner.setValue((int) (existing.rule().warnThresholdSeconds() / 60));
            graceSecondsSpinner.setValue(existing.rule().gracePeriodSeconds());
            killDescendantsCheck.setSelected(existing.rule().killDescendants());
            enabledCheck.setSelected(existing.rule().enabled());
        } else if (prefilledInstalledApp != null) {
            applyInstalledApp(prefilledInstalledApp);
        }

        add(form, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        JButton cancelBtn = new JButton("Cancel");
        JButton saveBtn = new JButton("Save Rule");
        cancelBtn.addActionListener(e -> dispose());
        saveBtn.addActionListener(e -> onSave(ruleService, existing));
        buttons.add(cancelBtn);
        buttons.add(saveBtn);
        add(buttons, BorderLayout.SOUTH);

        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    private void applyInstalledApp(InstalledApp app) {
        displayNameField.setText(app.displayName());
        processNameField.setText(app.executableName());
        if (app.executablePath() != null && !app.executablePath().isBlank()) {
            pathHintField.setText(app.executablePath());
        }
    }

    public boolean showAndSave() {
        setVisible(true);
        return saved;
    }

    private void onSave(RuleService ruleService, RuleService.AppWithRule existing) {
        try {
            long budgetSeconds = ((Integer) budgetMinutesSpinner.getValue()) * 60L;
            long warnSeconds = ((Integer) warnMinutesSpinner.getValue()) * 60L;
            int graceSeconds = (Integer) graceSecondsSpinner.getValue();

            if (existing == null) {
                ruleService.createApplicationWithRule(
                        displayNameField.getText(),
                        processNameField.getText(),
                        pathHintField.getText(),
                        budgetSeconds,
                        warnSeconds,
                        graceSeconds,
                        killDescendantsCheck.isSelected(),
                        enabledCheck.isSelected()
                );
            } else {
                ruleService.updateApplicationAndRule(
                        existing.application().id(),
                        displayNameField.getText(),
                        processNameField.getText(),
                        pathHintField.getText(),
                        budgetSeconds,
                        warnSeconds,
                        graceSeconds,
                        killDescendantsCheck.isSelected(),
                        enabledCheck.isSelected()
                );
            }
            saved = true;
            dispose();
        } catch (RuntimeException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Invalid Rule", JOptionPane.ERROR_MESSAGE);
        }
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
