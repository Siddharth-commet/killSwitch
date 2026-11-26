package com.killswitch.ui;

import com.killswitch.process.InstalledApp;
import com.killswitch.process.InstalledAppDiscovery;
import com.killswitch.service.RuleService;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Modal browser allowing users to search installed OS applications and pick one for the watchlist.
 */
public class InstalledAppsDialog extends JDialog {
    private final InstalledAppDiscovery discovery;
    private final Set<String> watchedProcesses;

    private final InstalledTableModel tableModel = new InstalledTableModel();
    private final JTable table = new JTable(tableModel);
    private final JTextField searchField = new JTextField(26);
    private final JLabel statusLabel = new JLabel("Scanning installed Windows applications...");
    private final JProgressBar loadingBar = new JProgressBar();
    private final JButton refreshBtn = new JButton("Rescan OS");
    private final JButton selectBtn = new JButton("Add to Watchlist");

    private List<InstalledApp> cachedApps;
    private InstalledApp selectedApp;

    public InstalledAppsDialog(
            Window owner,
            InstalledAppDiscovery discovery,
            RuleService ruleService,
            List<InstalledApp> initialCache
    ) {
        super(owner, "Browse Installed Applications (Windows)", ModalityType.APPLICATION_MODAL);
        this.discovery = discovery;
        this.cachedApps = initialCache;
        this.watchedProcesses = new HashSet<>();
        for (RuleService.AppWithRule entry : ruleService.listApplicationsWithRules()) {
            watchedProcesses.add(entry.application().processName());
        }

        setSize(860, 520);
        setLocationRelativeTo(owner);
        setLayout(new BorderLayout(8, 8));

        JPanel top = new JPanel(new BorderLayout(8, 4));
        top.setBorder(BorderFactory.createEmptyBorder(10, 10, 4, 10));

        JPanel searchRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        searchRow.add(new JLabel("Search installed apps:"));
        searchRow.add(searchField);
        refreshBtn.addActionListener(e -> loadAppsAsync());
        searchRow.add(refreshBtn);

        JPanel progressRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        loadingBar.setIndeterminate(true);
        loadingBar.setPreferredSize(new java.awt.Dimension(130, 16));
        progressRow.add(statusLabel);
        progressRow.add(loadingBar);

        top.add(searchRow, BorderLayout.WEST);
        top.add(progressRow, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(25);
        table.getColumnModel().getColumn(0).setPreferredWidth(210);
        table.getColumnModel().getColumn(1).setPreferredWidth(150);
        table.getColumnModel().getColumn(2).setPreferredWidth(120);
        table.getColumnModel().getColumn(3).setPreferredWidth(90);
        table.getColumnModel().getColumn(4).setPreferredWidth(270);
        table.getColumnModel().getColumn(2).setCellRenderer(new WatchStatusRenderer());
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && table.getSelectedRow() >= 0) {
                    confirmSelection();
                }
            }
        });

        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
        add(scrollPane, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        JButton cancelBtn = new JButton("Cancel");
        selectBtn.addActionListener(e -> confirmSelection());
        cancelBtn.addActionListener(e -> dispose());
        bottom.add(cancelBtn);
        bottom.add(selectBtn);
        add(bottom, BorderLayout.SOUTH);

        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyFilter();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyFilter();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                applyFilter();
            }
        });

        if (cachedApps != null && !cachedApps.isEmpty()) {
            loadingBar.setVisible(false);
            statusLabel.setText(cachedApps.size() + " installed apps found");
            applyFilter();
        } else {
            loadAppsAsync();
        }
    }

    public InstalledApp showAndGetSelection() {
        setVisible(true);
        return selectedApp;
    }

    public List<InstalledApp> getDiscoveredApps() {
        return cachedApps != null ? cachedApps : List.of();
    }

    private void loadAppsAsync() {
        refreshBtn.setEnabled(false);
        selectBtn.setEnabled(false);
        loadingBar.setVisible(true);
        statusLabel.setText("Scanning installed Windows applications...");

        new SwingWorker<List<InstalledApp>, Void>() {
            @Override
            protected List<InstalledApp> doInBackground() {
                return discovery.discoverInstalledApps();
            }

            @Override
            protected void done() {
                refreshBtn.setEnabled(true);
                selectBtn.setEnabled(true);
                loadingBar.setVisible(false);
                try {
                    cachedApps = get();
                    statusLabel.setText(cachedApps.size() + " installed apps found");
                    applyFilter();
                } catch (Exception ex) {
                    statusLabel.setText("Scan failed");
                    JOptionPane.showMessageDialog(
                            InstalledAppsDialog.this,
                            "Could not scan installed applications: " + ex.getMessage(),
                            "Discovery Error",
                            JOptionPane.ERROR_MESSAGE
                    );
                }
            }
        }.execute();
    }

    private void applyFilter() {
        List<InstalledApp> source = cachedApps != null ? cachedApps : List.of();
        String q = searchField.getText().trim().toLowerCase(Locale.ROOT);
        List<InstalledApp> filtered = new ArrayList<>();
        for (InstalledApp app : source) {
            if (q.isEmpty()
                    || app.displayName().toLowerCase(Locale.ROOT).contains(q)
                    || app.executableName().toLowerCase(Locale.ROOT).contains(q)
                    || (app.executablePath() != null && app.executablePath().toLowerCase(Locale.ROOT).contains(q))) {
                filtered.add(app);
            }
        }
        tableModel.setRows(filtered, watchedProcesses);
    }

    private void confirmSelection() {
        int row = table.getSelectedRow();
        if (row < 0) {
            return;
        }
        InstalledApp candidate = tableModel.getRowAt(row);
        if (watchedProcesses.contains(candidate.executableName())) {
            JOptionPane.showMessageDialog(
                    this,
                    "\"" + candidate.displayName() + "\" (" + candidate.executableName() + ") is already in your watchlist.",
                    "Already Tracked",
                    JOptionPane.INFORMATION_MESSAGE
            );
            return;
        }
        selectedApp = candidate;
        dispose();
    }

    private static class InstalledTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"Application", "Process (.exe)", "Watchlist", "Source", "Executable Path"};
        private List<InstalledApp> rows = List.of();
        private Set<String> watched = Set.of();

        void setRows(List<InstalledApp> rows, Set<String> watched) {
            this.rows = rows;
            this.watched = watched;
            fireTableDataChanged();
        }

        InstalledApp getRowAt(int index) {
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
            InstalledApp app = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> app.displayName();
                case 1 -> app.executableName();
                case 2 -> watched.contains(app.executableName()) ? "In Watchlist" : "Available";
                case 3 -> app.source();
                case 4 -> app.executablePath() != null ? app.executablePath() : "";
                default -> "";
            };
        }
    }

    private static class WatchStatusRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column
        ) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            label.setFont(label.getFont().deriveFont(Font.BOLD, 11.5f));
            if (!isSelected && value instanceof String s) {
                if ("In Watchlist".equals(s)) {
                    label.setBackground(new Color(219, 234, 254));
                    label.setForeground(new Color(30, 64, 175));
                } else {
                    label.setBackground(new Color(240, 253, 244));
                    label.setForeground(new Color(21, 128, 61));
                }
            }
            return label;
        }
    }
}
