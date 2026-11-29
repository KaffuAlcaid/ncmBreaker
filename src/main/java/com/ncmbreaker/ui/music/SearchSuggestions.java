package com.ncmbreaker.ui.music;

import com.ncmbreaker.DarkTheme;
import com.ncmbreaker.app.AppSettingsStore;
import com.ncmbreaker.netease.auth.LoginSession;
import com.ncmbreaker.netease.music.MusicModels.SearchType;
import com.ncmbreaker.netease.music.MusicService;
import com.ncmbreaker.playlist.MusicLink;
import com.ncmbreaker.ui.UiIcons;
import com.ncmbreaker.ui.UiStyle;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.*;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class SearchSuggestions implements AutoCloseable {
    private enum Kind { DIRECT_ID, HISTORY, SUGGESTION }
    private record Item(String query, Kind kind) { }

    private final JTextField field;
    private final AppSettingsStore settings;
    private final Supplier<LoginSession> session;
    private final Supplier<SearchType> type;
    private final Consumer<String> openDirectId;
    private final Runnable submit;
    private final JPopupMenu popup = new JPopupMenu();
    private final DefaultListModel<Item> model = new DefaultListModel<>();
    private final JList<Item> list = new JList<>(model);
    private final JButton clearButton = UiStyle.ghostButton("清除搜索历史", UiIcons.trash());
    private final JPanel clearFooter = new JPanel(new BorderLayout());
    private final Timer timer = new Timer(320, event -> request());
    private SwingWorker<List<String>, Void> worker;
    private long generation;
    private boolean changing;
    private boolean closed;

    SearchSuggestions(JTextField field, AppSettingsStore settings, Supplier<LoginSession> session,
                      Supplier<SearchType> type, Consumer<String> openDirectId, Runnable submit) {
        this.field = field;
        this.settings = settings;
        this.session = session;
        this.type = type;
        this.openDirectId = openDirectId;
        this.submit = submit;

        timer.setRepeats(false);
        popup.setFocusable(false);
        popup.setLayout(new BorderLayout());
        popup.setBorder(BorderFactory.createLineBorder(DarkTheme.BORDER));

        list.setFocusable(false);
        list.setFixedCellHeight(34);
        list.setBackground(DarkTheme.ELEVATED);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> source, Object value, int index, boolean selected, boolean focus) {
                var label = (JLabel) super.getListCellRendererComponent(source, value, index, selected, false);
                var item = (Item) value;
                label.putClientProperty("html.disable", Boolean.TRUE);
                label.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
                label.setIconTextGap(8);
                switch (item.kind()) {
                    case DIRECT_ID -> {
                        label.setIcon(UiIcons.chevronRight());
                        label.setText("按" + type.get() + " ID 直接打开：" + item.query());
                        label.setForeground(selected ? Color.WHITE : DarkTheme.PRIMARY_HOVER);
                    }
                    case HISTORY -> {
                        label.setIcon(UiIcons.history());
                        label.setText(item.query());
                        label.setForeground(selected ? DarkTheme.TEXT : DarkTheme.MUTED);
                    }
                    case SUGGESTION -> {
                        label.setIcon(UiIcons.search());
                        label.setText(item.query());
                        label.setForeground(DarkTheme.TEXT);
                    }
                }
                label.setBackground(selected ? DarkTheme.SELECTION : DarkTheme.ELEVATED);
                return label;
            }
        });

        var scroll = UiStyle.scrollPane(list);
        scroll.getViewport().setBackground(DarkTheme.ELEVATED);
        popup.add(scroll, BorderLayout.CENTER);

        clearButton.setFocusable(false);
        clearButton.addActionListener(event -> {
            settings.clearSearchHistory(type.get());
            hide();
        });
        clearFooter.setBackground(DarkTheme.ELEVATED);
        clearFooter.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, DarkTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(4, 6, 4, 6)
        ));
        clearFooter.add(clearButton, BorderLayout.EAST);
        popup.add(clearFooter, BorderLayout.SOUTH);

        list.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) {
                int index = list.locationToIndex(event.getPoint());
                if (index >= 0 && list.getCellBounds(index, index).contains(event.getPoint())) {
                    list.setSelectedIndex(index);
                    accept();
                }
            }
        });
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { refresh(); }
            @Override public void removeUpdate(DocumentEvent event) { refresh(); }
            @Override public void changedUpdate(DocumentEvent event) { refresh(); }
        });
        field.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) { refresh(); }
            @Override public void focusLost(FocusEvent event) { hide(); }
        });
        bind("DOWN", "suggestion-next", () -> move(1));
        bind("UP", "suggestion-previous", () -> move(-1));
        bind("ESCAPE", "suggestion-close", this::hide);
        bind("ENTER", "suggestion-search", this::accept);
    }

    private void bind(String key, String name, Runnable action) {
        field.getInputMap().put(KeyStroke.getKeyStroke(key), name);
        field.getActionMap().put(name, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { action.run(); }
        });
    }

    private void move(int direction) {
        if (!popup.isVisible()) refresh();
        if (model.isEmpty()) return;
        int index = list.getSelectedIndex();
        list.setSelectedIndex(Math.floorMod(index < 0 ? (direction > 0 ? 0 : model.size() - 1) : index + direction, model.size()));
        list.ensureIndexIsVisible(list.getSelectedIndex());
    }

    private void accept() {
        var selected = popup.isVisible() ? list.getSelectedValue() : null;
        hide();
        if (selected != null && selected.kind() == Kind.DIRECT_ID) {
            openDirectId.accept(selected.query());
            return;
        }
        changing = true;
        try {
            if (selected != null) field.setText(selected.query());
        } finally {
            changing = false;
        }
        submit.run();
    }

    void hide() {
        generation++;
        timer.stop();
        if (worker != null) worker.cancel(true);
        worker = null;
        popup.setVisible(false);
    }

    void refresh() {
        if (changing || closed) return;
        hide();
        model.clear();
        if (!field.hasFocus()) return;

        var raw = field.getText().strip();
        if (MusicLink.looksLikeLinkInput(raw)) return;

        if (raw.matches("[1-9][0-9]{3,18}")) {
            model.addElement(new Item(raw, Kind.DIRECT_ID));
        }

        var query = raw.toLowerCase(Locale.ROOT);
        var historyMatches = settings.searchHistory(type.get()).stream()
                .filter(value -> value.toLowerCase(Locale.ROOT).contains(query))
                .limit(7)
                .toList();
        historyMatches.forEach(value -> model.addElement(new Item(value, Kind.HISTORY)));
        clearFooter.setVisible(!historyMatches.isEmpty());

        show();
        if (!query.isEmpty() && !raw.startsWith("#") && session.get() != null) {
            timer.restart();
        }
    }

    private void request() {
        if (closed || session.get() == null) return;
        long current = generation;
        var account = session.get();
        var selectedType = type.get();
        var query = field.getText().strip();
        if (query.isEmpty() || MusicLink.looksLikeLinkInput(query) || query.startsWith("#")) return;

        worker = new SwingWorker<>() {
            @Override protected List<String> doInBackground() throws Exception {
                return new MusicService(account).suggestions(query, selectedType);
            }
            @Override protected void done() {
                if (closed || current != generation || account != session.get() || selectedType != type.get()) return;
                worker = null;
                try {
                    for (var value : get()) {
                        boolean exists = false;
                        for (int i = 0; i < model.size(); i++) {
                            if (model.get(i).kind() != Kind.DIRECT_ID && model.get(i).query().equals(value)) {
                                exists = true;
                                break;
                            }
                        }
                        if (!exists && model.size() < 10) {
                            model.addElement(new Item(value, Kind.SUGGESTION));
                        }
                    }
                    show();
                } catch (Exception ignored) {
                }
            }
        };
        worker.execute();
    }

    private void show() {
        if (model.isEmpty() || !field.isShowing() || !field.hasFocus()) return;
        int footerHeight = clearFooter.isVisible() ? 36 : 0;
        popup.setPopupSize(Math.max(280, field.getWidth()), Math.min(8, model.size()) * 34 + footerHeight + 4);
        popup.show(field, 0, field.getHeight() + 4);
    }

    @Override
    public void close() {
        closed = true;
        hide();
    }
}
