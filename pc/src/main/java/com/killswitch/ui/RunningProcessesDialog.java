package com.killswitch.ui;

import com.killswitch.process.ProcessScanner;
import com.killswitch.service.RuleService;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Modal picker displaying currently running processes discovered via {@link ProcessScanner}.
 */
public class RunningProcessesDialog extends JDialog {
    private final ProcessTableModel tableModel = new ProcessTableModel();
    private final JTable table = new JTable(tableModel);
    private final JTextField searchField = new JTextField(24);
    private final List<RuleService.RunningProcessSummary> allProcesses;
    private RuleService.RunningProcessSummary selectedProcess;

    public RunningProcessesDialog(Window owner, ProcessScanner scanner, RuleService ruleService) {
        super(owner, "Select Running Application", ModalityType.APPLICATION_MODAL);
        this.allProcesses = ruleService.listRunningProcessSummaries(scanner);

        setSize(720, 440);
        setLocationRelativeTo(owner);
        setLayout(new BorderLayout(8, 8));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        top.add(new JLabel("Filter:"));
        top.add(searchField);
        add(top, BorderLayout.NORTH);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(24);
        table.getColumnModel().getColumn(0).setPreferredWidth(180);
        table.getColumnModel().getColumn(1).setPreferredWidth(70);
        table.getColumnModel().getColumn(2).setPreferredWidth(420);
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && table.getSelectedRow() >= 0) {
                    confirmSelection();
                }
            }
        });

        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        add(scrollPane, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        JButton selectBtn = new JButton("Select Process");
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

        applyFilter();
    }

    public RuleService.RunningProcessSummary showAndGetSelection() {
        setVisible(true);
        return selectedProcess;
    }

    private void applyFilter() {
        String q = searchField.getText().trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            tableModel.setRows(allProcesses);
        } else {
            List<RuleService.RunningProcessSummary> filtered = new ArrayList<>();
            for (RuleService.RunningProcessSummary row : allProcesses) {
                if (row.executableName().contains(q)
                        || (row.sampleCommand() != null && row.sampleCommand().toLowerCase(Locale.ROOT).contains(q))) {
                    filtered.add(row);
                }
            }
            tableModel.setRows(filtered);
        }
    }

    private void confirmSelection() {
        int row = table.getSelectedRow();
        if (row >= 0) {
            selectedProcess = tableModel.getRowAt(row);
            dispose();
        }
    }

    private static class ProcessTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"Executable", "PIDs", "Command Path"};
        private List<RuleService.RunningProcessSummary> rows = List.of();

        void setRows(List<RuleService.RunningProcessSummary> rows) {
            this.rows = rows;
            fireTableDataChanged();
        }

        RuleService.RunningProcessSummary getRowAt(int index) {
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
            RuleService.RunningProcessSummary item = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> item.executableName();
                case 1 -> item.instanceCount();
                case 2 -> item.sampleCommand();
                default -> "";
            };
        }
    }
}
