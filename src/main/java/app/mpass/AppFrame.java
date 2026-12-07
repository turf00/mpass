package app.mpass;

import java.awt.AWTEvent;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JPopupMenu;
import javax.swing.JMenuItem;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;
import javax.swing.table.DefaultTableModel;

public final class AppFrame extends JFrame {
    private final Config config;
    private final ClipboardGuard clipboard;
    private final InactivityLock inactivity;
    private final AWTEventListener activityListener;
    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final JPanel gate = new JPanel(new BorderLayout(8, 8));
    private final javax.swing.DefaultListModel<Entry> entryModel = new javax.swing.DefaultListModel<>();
    private final JList<Entry> entryList = new JList<>(entryModel);
    private final JTextField search = new JTextField();
    private final JLabel status = new JLabel(" ");
    private Vault vault;
    private boolean busy;
    private JDialog editor;
    private boolean editorDirty;

    public AppFrame(Config config) {
        super("mpass");
        this.config = config;
        this.clipboard = new ClipboardGuard(config.clipboardSeconds());
        this.inactivity = new InactivityLock(config.inactivitySeconds(), this::lock);
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        var screen = UiSizing.availableScreen();
        setMinimumSize(UiSizing.fit(UiSizing.pixels(680, config.uiScale()),
                UiSizing.pixels(460, config.uiScale()), screen, 0.75));
        setSize(UiSizing.fit(UiSizing.pixels(1000, config.uiScale()),
                UiSizing.pixels(700, config.uiScale()), screen, 0.85));
        setLocationRelativeTo(null);
        content.add(gate, "gate");
        content.add(vaultPanel(), "vault");
        add(content);
        showGate();
        activityListener = event -> {
            if (vault == null || busy || !(event.getSource() instanceof Component component)) return;
            if (SwingUtilities.isDescendingFrom(component, this)
                    || (editor != null && SwingUtilities.isDescendingFrom(component, editor))) {
                inactivity.activity();
            }
        };
        Toolkit.getDefaultToolkit().addAWTEventListener(activityListener,
                AWTEvent.KEY_EVENT_MASK | AWTEvent.MOUSE_EVENT_MASK | AWTEvent.MOUSE_MOTION_EVENT_MASK);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                if (!busy) dispose();
            }
            @Override public void windowClosed(WindowEvent event) {
                clipboard.clear();
                inactivity.stop();
                Toolkit.getDefaultToolkit().removeAWTEventListener(activityListener);
                if (vault != null) vault.lock();
            }
        });
    }

    private void showGate() {
        gate.removeAll();
        boolean exists = java.nio.file.Files.exists(config.vaultPath());
        JPanel form = new JPanel(new GridLayout(0, 1, 5, 5));
        form.add(new JLabel(exists ? "Unlock vault: " + config.vaultPath() :
                "Create vault: " + config.vaultPath()));
        JPasswordField password = new JPasswordField(24);
        form.add(new JLabel("Master password"));
        form.add(password);
        JPasswordField confirm = null;
        if (!exists) {
            confirm = new JPasswordField(24);
            form.add(new JLabel("Confirm master password"));
            form.add(confirm);
        }
        JPasswordField confirmation = confirm;
        JButton submit = new JButton(exists ? "Unlock" : "Create vault");
        submit.addActionListener(event -> {
            char[] secret = password.getPassword();
            char[] repeated = confirmation == null ? null : confirmation.getPassword();
            password.setText("");
            if (confirmation != null) confirmation.setText("");
            if (secret.length == 0 || (repeated != null && !Arrays.equals(secret, repeated))) {
                Arrays.fill(secret, '\0');
                if (repeated != null) Arrays.fill(repeated, '\0');
                error("Enter a master password and matching confirmation.");
                return;
            }
            if (repeated != null) Arrays.fill(repeated, '\0');
            runTask(() -> {
                try {
                    return exists ? Vault.open(config.vaultPath(), secret) : Vault.create(config.vaultPath(), secret);
                } finally {
                    Arrays.fill(secret, '\0');
                }
            }, opened -> {
                vault = opened;
                refresh();
                cards.show(content, "vault");
                inactivity.resume();
            });
        });
        password.addActionListener(event -> submit.doClick());
        JPanel center = new JPanel(new FlowLayout());
        JPanel box = new JPanel(new BorderLayout(8, 8));
        box.add(form, BorderLayout.CENTER);
        box.add(submit, BorderLayout.SOUTH);
        center.add(box);
        gate.add(center, BorderLayout.CENTER);
        gate.revalidate();
        gate.repaint();
        cards.show(content, "gate");
    }

    private JPanel vaultPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        JPanel actions = new JPanel(new GridLayout(0, 3, UiSizing.pixels(8, config.uiScale()),
                UiSizing.pixels(8, config.uiScale())));
        button(actions, "Add", () -> edit(null));
        button(actions, "Edit", () -> { if (selected() != null) edit(selected()); });
        button(actions, "Delete", this::delete);
        button(actions, "Copy password", this::copyPassword);
        button(actions, "Change master password", this::changeMaster);
        button(actions, "Lock", this::lock);
        JPanel top = new JPanel(new BorderLayout(4, 4));
        top.add(actions, BorderLayout.NORTH);
        JPanel filter = new JPanel(new BorderLayout(4, 4));
        filter.add(new JLabel("Search entries"), BorderLayout.WEST);
        filter.add(search, BorderLayout.CENTER);
        top.add(filter, BorderLayout.SOUTH);
        panel.add(top, BorderLayout.NORTH);
        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { if (vault != null) refresh(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { if (vault != null) refresh(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { if (vault != null) refresh(); }
        });
        entryList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        entryList.addMouseListener(new java.awt.event.MouseAdapter() {
            private void showEntryMenu(java.awt.event.MouseEvent event) {
                if (!event.isPopupTrigger()) return;
                int index = entryList.locationToIndex(event.getPoint());
                if (index < 0 || !entryList.getCellBounds(index, index).contains(event.getPoint())) return;
                entryList.setSelectedIndex(index);
                JPopupMenu menu = new JPopupMenu();
                JMenuItem username = new JMenuItem("Copy username");
                username.addActionListener(action -> copyUsername());
                menu.add(username);
                JMenuItem password = new JMenuItem("Copy password");
                password.addActionListener(action -> copyPassword());
                menu.add(password);
                menu.show(entryList, event.getX(), event.getY());
            }

            @Override public void mousePressed(java.awt.event.MouseEvent event) { showEntryMenu(event); }
            @Override public void mouseReleased(java.awt.event.MouseEvent event) { showEntryMenu(event); }
            @Override public void mouseClicked(java.awt.event.MouseEvent event) {
                if (event.getClickCount() == 2 && selected() != null) edit(selected());
            }
        });
        panel.add(new JScrollPane(entryList), BorderLayout.CENTER);
        panel.add(status, BorderLayout.SOUTH);
        return panel;
    }

    private static void button(JPanel panel, String label, Runnable action) {
        JButton button = new JButton(label);
        button.addActionListener(event -> action.run());
        panel.add(button);
    }

    private Entry selected() { return entryList.getSelectedValue(); }

    private void refresh() {
        entryModel.clear();
        String filter = search.getText().toLowerCase(java.util.Locale.ROOT);
        vault.entries().stream().sorted(java.util.Comparator.comparing(Entry::name, String.CASE_INSENSITIVE_ORDER))
                .filter(entry -> entry.name().toLowerCase(java.util.Locale.ROOT).contains(filter)
                        || entry.username().toLowerCase(java.util.Locale.ROOT).contains(filter))
                .forEach(entryModel::addElement);
        status.setText(entryModel.size() + " entries shown");
    }

    private void copyPassword() {
        Entry entry = selected();
        if (entry == null) return;
        copyText(entry.password(), "Password");
    }

    private void copyUsername() {
        Entry entry = selected();
        if (entry == null) return;
        copyText(entry.username(), "Username");
    }

    private void copyText(String text, String label) {
        try {
            clipboard.copy(text);
            status.setText(label + " copied; clipboard clears in " + config.clipboardSeconds() + " seconds.");
        } catch (IllegalStateException ex) {
            error("Clipboard is currently unavailable.");
        }
    }

    private void delete() {
        Entry entry = selected();
        if (entry == null || JOptionPane.showConfirmDialog(this, "Delete " + entry.name() + "?", "Delete entry",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        List<Entry> updated = new ArrayList<>(vault.entries());
        updated.removeIf(item -> item.id().equals(entry.id()));
        runTask(() -> { vault.save(updated); return null; }, ignored -> refresh());
    }

    private void edit(Entry original) {
        if (busy || editor != null) return;
        inactivity.pause();
        editorDirty = false;
        JDialog dialog = new JDialog(this, original == null ? "Add entry" : "Edit entry", Dialog.ModalityType.APPLICATION_MODAL);
        editor = dialog;
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        JTextField name = new JTextField(original == null ? "" : original.name(), 30);
        JTextField username = new JTextField(original == null ? "" : original.username(), 30);
        JPasswordField password = new JPasswordField(original == null ? "" : original.password(), 18);
        JPanel passwordControls = new JPanel(new BorderLayout(UiSizing.pixels(8, config.uiScale()), 0));
        JButton generate = new JButton("Generate");
        generate.addActionListener(event -> {
            String requested = JOptionPane.showInputDialog(dialog,
                    "Password length (" + PasswordGenerator.MIN_LENGTH + "–" + PasswordGenerator.MAX_LENGTH + "):",
                    Integer.toString(PasswordGenerator.DEFAULT_LENGTH));
            if (requested == null) return;
            try {
                char[] generated = PasswordGenerator.generate(Integer.parseInt(requested.trim()));
                try {
                    password.setText(new String(generated));
                } finally {
                    Arrays.fill(generated, '\0');
                }
            } catch (IllegalArgumentException ex) {
                error("Password length must be a number between " + PasswordGenerator.MIN_LENGTH
                        + " and " + PasswordGenerator.MAX_LENGTH + ".");
            }
        });
        passwordControls.add(password, BorderLayout.CENTER);
        passwordControls.add(generate, BorderLayout.EAST);
        JPanel fields = new JPanel(new GridLayout(0, 2, 8, 8));
        fields.add(new JLabel("Name")); fields.add(name);
        fields.add(new JLabel("Username")); fields.add(username);
        fields.add(new JLabel("Password")); fields.add(passwordControls);
        DefaultTableModel model = new DefaultTableModel(new Object[] {"Key", "Value"}, 0);
        if (original != null) original.fields().forEach((key, value) -> model.addRow(new Object[] {key, value}));
        JTable table = new JTable(model);
        table.setRowHeight(UiSizing.pixels(table.getRowHeight(), config.uiScale()));
        buttonRow(dialog, model, table, name, username, password, original);
        JPanel main = new JPanel(new BorderLayout(8, 8));
        main.add(fields, BorderLayout.NORTH);
        main.add(new JScrollPane(table), BorderLayout.CENTER);
        dialog.add(main, BorderLayout.CENTER);
        dialog.setMinimumSize(UiSizing.fit(UiSizing.pixels(480, config.uiScale()),
                UiSizing.pixels(340, config.uiScale()), UiSizing.availableScreen(), 0.7));
        dialog.setSize(UiSizing.fit(Math.min(UiSizing.pixels(700, config.uiScale()), getWidth() - 40),
                Math.min(UiSizing.pixels(520, config.uiScale()), getHeight() - 40), UiSizing.availableScreen(), 0.9));
        dialog.setLocationRelativeTo(this);
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                if (!busy) dialog.dispose();
            }
            @Override public void windowClosed(WindowEvent event) {
                password.setText("");
                editor = null;
                if (vault != null) inactivity.resume();
            }
        });
        dialog.setVisible(true);
    }

    private void buttonRow(JDialog dialog, DefaultTableModel model, JTable table, JTextField name,
                           JTextField username, JPasswordField password, Entry original) {
        JPanel controls = new JPanel(new GridLayout(0, 3, UiSizing.pixels(8, config.uiScale()),
                UiSizing.pixels(8, config.uiScale())));
        button(controls, "Add field", () -> { if (!busy) model.addRow(new Object[] {"", ""}); });
        button(controls, "Remove field", () -> {
            if (!busy && table.getSelectedRow() >= 0) model.removeRow(table.getSelectedRow());
        });
        button(controls, "Cancel", () -> { if (!busy) dialog.dispose(); });
        button(controls, "Lock", () -> {
            if (busy) return;
            if ((editorDirty || table.isEditing()) && JOptionPane.showConfirmDialog(dialog, "Discard unfinished changes and lock?",
                    "Lock vault", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
            dialog.dispose();
            lock();
        });
        button(controls, "Save", () -> {
            if (busy) return;
            if (table.isEditing()) table.getCellEditor().stopCellEditing();
            Map<String, String> extras = new LinkedHashMap<>();
            for (int row = 0; row < model.getRowCount(); row++) {
                String key = String.valueOf(model.getValueAt(row, 0)).trim();
                String value = String.valueOf(model.getValueAt(row, 1));
                if (key.isBlank() || extras.putIfAbsent(key, value) != null) {
                    error("Field keys must be nonempty and unique.");
                    return;
                }
            }
            char[] chars = password.getPassword();
            Entry entry;
            try {
                entry = new Entry(original == null ? UUID.randomUUID() : original.id(), name.getText().trim(),
                        username.getText(), new String(chars), extras);
            } catch (IllegalArgumentException ex) {
                error(ex.getMessage());
                return;
            } finally {
                Arrays.fill(chars, '\0');
            }
            List<Entry> updated = new ArrayList<>(vault.entries());
            if (original != null) updated.removeIf(item -> item.id().equals(original.id()));
            updated.add(entry);
            runTask(() -> { vault.save(updated); return null; }, ignored -> {
                refresh();
                dialog.dispose();
            });
        });
        // All editor modifications count as unfinished until Save completes.
        javax.swing.event.DocumentListener changed = new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { editorDirty = true; }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { editorDirty = true; }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { editorDirty = true; }
        };
        name.getDocument().addDocumentListener(changed);
        username.getDocument().addDocumentListener(changed);
        password.getDocument().addDocumentListener(changed);
        model.addTableModelListener(event -> editorDirty = true);
        dialog.add(controls, BorderLayout.SOUTH);
    }

    private void changeMaster() {
        inactivity.pause();
        JPasswordField current = new JPasswordField();
        JPasswordField next = new JPasswordField();
        JPasswordField confirm = new JPasswordField();
        JPanel form = new JPanel(new GridLayout(0, 2, 8, 8));
        form.add(new JLabel("Current master password")); form.add(current);
        form.add(new JLabel("New master password")); form.add(next);
        form.add(new JLabel("Confirm new password")); form.add(confirm);
        if (JOptionPane.showConfirmDialog(this, form, "Change master password",
                JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
            inactivity.resume();
            return;
        }
        char[] oldSecret = current.getPassword();
        char[] newSecret = next.getPassword();
        char[] repeated = confirm.getPassword();
        current.setText(""); next.setText(""); confirm.setText("");
        if (newSecret.length == 0 || !Arrays.equals(newSecret, repeated)) {
            Arrays.fill(oldSecret, '\0'); Arrays.fill(newSecret, '\0'); Arrays.fill(repeated, '\0');
            error("Enter a new master password and matching confirmation.");
            inactivity.resume();
            return;
        }
        Arrays.fill(repeated, '\0');
        runTask(() -> {
            try {
                if (!vault.verifyPassword(oldSecret)) throw new VaultException("Incorrect current master password");
                vault.changeMasterPassword(newSecret);
                return null;
            } finally {
                Arrays.fill(oldSecret, '\0'); Arrays.fill(newSecret, '\0');
            }
        }, ignored -> status.setText("Master password changed."));
    }

    private void lock() {
        if (vault == null || busy) return;
        if (editor != null) editor.dispose();
        inactivity.pause();
        clipboard.clear();
        entryModel.clear();
        vault.lock();
        vault = null;
        search.setText("");
        showGate();
    }

    private void error(String message) {
        JOptionPane.showMessageDialog(this, message, "mpass", JOptionPane.ERROR_MESSAGE);
    }

    @FunctionalInterface private interface Job<T> { T run() throws Exception; }

    private <T> void runTask(Job<T> job, java.util.function.Consumer<T> success) {
        if (busy) return;
        busy = true;
        if (vault != null) inactivity.pause();
        JPanel glass = (JPanel) getGlassPane();
        glass.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        glass.setVisible(true);
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return job.run(); }
            @Override protected void done() {
                busy = false;
                glass.setVisible(false);
                try {
                    success.accept(get());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    error("Operation interrupted.");
                } catch (ExecutionException ex) {
                    error(ex.getCause().getMessage());
                } finally {
                    if (vault != null && editor == null) inactivity.resume();
                }
            }
        }.execute();
    }
}
