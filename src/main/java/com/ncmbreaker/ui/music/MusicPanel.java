package com.ncmbreaker.ui.music;

import com.formdev.flatlaf.FlatClientProperties;
import com.ncmbreaker.DarkTheme;
import com.ncmbreaker.app.AppSettingsStore;
import com.ncmbreaker.app.AppSettingsStore.Directory;
import com.ncmbreaker.app.AppSettingsStore.Option;
import com.ncmbreaker.audio.AudioPreviewPlayer;
import com.ncmbreaker.audio.OutputPlanner;
import com.ncmbreaker.audio.ProcessingOptions;
import com.ncmbreaker.download.DownloadManager;
import com.ncmbreaker.netease.auth.LoginSession;
import com.ncmbreaker.netease.music.MusicException;
import com.ncmbreaker.netease.music.MusicModels.*;
import com.ncmbreaker.playlist.MusicLink;
import com.ncmbreaker.playlist.PlaylistWorkbook;
import com.ncmbreaker.ui.UiIcons;
import com.ncmbreaker.ui.UiStyle;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.ItemEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;

public final class MusicPanel extends JPanel implements AutoCloseable {
    private final AppSettingsStore settings;
    private final MusicController controller = new MusicController(this);
    private final MusicTableModel songs = new MusicTableModel();
    private final DownloadQueue queue = new DownloadQueue();
    private final JButton subscriptionsButton = UiStyle.button("我的订阅");
    private final PlaylistSubscriptions subscriptions = new PlaylistSubscriptions(queue.manager, this::showStatus);
    private final JTable songTable = new JTable(songs) {
        @Override public void changeSelection(int row, int column, boolean toggle, boolean extend) {
            if (convertColumnIndexToModel(column) == 0 && !extend) {
                var selection = (DefaultListSelectionModel) getSelectionModel();
                selection.setAnchorSelectionIndex(row);
                selection.moveLeadSelectionIndex(row);
                return;
            }
            super.changeSelection(row, column, toggle, extend);
        }
    };
    private final TableRowSorter<MusicTableModel> sorter = new TableRowSorter<>(songs);
    private final CollectionSearchTableModel searchCollections = new CollectionSearchTableModel();
    private final JTable searchCollectionTable = new JTable(searchCollections);
    private final JScrollPane songScroll = UiStyle.scrollPane(songTable);
    private final JScrollPane collectionScroll = UiStyle.scrollPane(searchCollectionTable);
    private final JPanel resultTables = new JPanel(new CardLayout());
    private final JPanel rightCards = new JPanel(new CardLayout());
    private final JPanel filterArea = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
    private final JPanel pagination = new JPanel(new BorderLayout(12, 0));
    private final JLabel pageRange = new JLabel();
    private final JLabel pageNumber = new JLabel();
    private final JButton previousPage = UiStyle.iconButton(UiIcons.chevronLeft(), "上一页");
    private final JButton nextPage = UiStyle.iconButton(UiIcons.chevronRight(), "下一页");
    private final DefaultListModel<Playlist> playlistModel = new DefaultListModel<>();
    private final JList<Playlist> playlistList = new JList<>(playlistModel);
    private final JComboBox<Category> category = new JComboBox<>(Category.values());
    private final JToggleButton single = new JToggleButton("歌曲", true);
    private final JToggleButton playlistLink = new JToggleButton("歌单");
    private final JToggleButton albumLink = new JToggleButton("专辑");
    private final JToggleButton artistLink = new JToggleButton("歌手");
    private final JTextField link = UiStyle.searchField("搜索歌曲、歌手，或粘贴网易云链接 / 分享口令 / #ID");
    private final JTextField filter = UiStyle.searchField("筛选列表内歌曲…");
    private final JTextField output = new JTextField();
    private final JCheckBoxMenuItem tags = new JCheckBoxMenuItem("写入歌曲标签", true);
    private final JCheckBoxMenuItem cover = new JCheckBoxMenuItem("嵌入专辑封面", true);
    private final JLabel title = new JLabel("音乐下载");
    private final JLabel status = new JLabel("请先登录网易云账号");
    private final JButton refresh = UiStyle.iconButton(UiIcons.refresh(), "刷新我的歌单");
    private final JButton open = UiStyle.primaryButton("搜索");
    private final JButton export = UiStyle.button("导出歌单", UiIcons.exportSheet());
    private final JButton downloadAll = UiStyle.primaryButton("下载全部", UiIcons.download());
    private final JButton downloadSelected = UiStyle.button("下载所选");
    private final JButton invertSongs = UiStyle.ghostButton("反选", null);
    private final JLabel selectedCount = new JLabel("已选 0 首");
    private final JPanel selectionSummaryWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    private final JButton returnPlaylist = UiStyle.ghostButton("返回原歌单", UiIcons.arrowLeft());
    private final JButton returnResults = UiStyle.ghostButton("返回搜索结果", UiIcons.arrowLeft());
    private final JToggleButton artistTopMode = new JToggleButton("热门歌曲", true);
    private final JToggleButton artistAlbumsMode = new JToggleButton("全部专辑");
    private final JPanel artistModeBar = UiStyle.segmentedGroup(artistTopMode, artistAlbumsMode);
    private final PreviewPillPanel previewBar = new PreviewPillPanel();
    private final AudioPreviewPlayer previewPlayer = new AudioPreviewPlayer(this::updatePreviewState);
    private final Timer previewAnimTimer = new Timer(80, event -> tickPreviewAnimation());
    private double previewAnimPhase;
    private final JLabel libraryStatus = new JLabel(" ");
    private final DownloadPanel downloads = new DownloadPanel(queue,
            task -> chooseQuality(task.song, task.context, task.options), this::outputDirectory);
    private final List<JDialog> dialogs = new ArrayList<>();
    private final Map<String, MusicViewState> batchViews = new HashMap<>();
    private final ArrayDeque<DownloadManager.BatchResult> batchResults = new ArrayDeque<>();
    private final Timer resultTimer = new Timer(250, event -> showNextBatchResult());
    private List<Playlist> playlists = List.of();
    private PlaylistContent currentContent;
    private SearchResult searchResult;
    private ArtistProfile currentArtist;
    private boolean showingArtistAlbums;
    private boolean changingArtistMode;
    private MusicViewState returnSearch;
    private MusicViewState returnView;
    private DownloadManager.Source retrySource;
    private DownloadManager.Destination retryDestination;
    private boolean choosingBatch;
    private boolean showingResult;
    private boolean songsLoading;
    private boolean exporting;
    private String accountName = "";
    private boolean changingList;
    private boolean changingLookup;
    private boolean changingSongSelection;
    private long viewGeneration;
    private DownloadBackground background;
    private boolean closed;
    private SearchSuggestions suggestions;
    private Runnable loginAction = () -> { };
    private Runnable showDownloadsAction = () -> { };
    private Runnable showMusicAction = () -> { };
    private Runnable taskSuccessListener = () -> { };
    private IntConsumer taskCountListener = count -> { };

    public MusicPanel(AppSettingsStore settings) {
        super(new BorderLayout());
        this.settings = settings;
        setBackground(DarkTheme.WINDOW);
        setOutputDirectory(defaultDownloadDirectory());
        tags.setSelected(settings.option(Option.DOWNLOAD_TAGS));
        cover.setSelected(settings.option(Option.DOWNLOAD_COVER));

        add(toolbar(), BorderLayout.NORTH);

        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, sidebar(), contentContainer());
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setBackground(DarkTheme.WINDOW);
        split.setDividerSize(1);
        split.setDividerLocation(236);
        split.setResizeWeight(0);
        add(split, BorderLayout.CENTER);
        add(destination(), BorderLayout.SOUTH);

        queue.addTableModelListener(event -> taskCountListener.accept(queue.tasks().size()));
        queue.setSuccessListener(this::taskSucceeded);
        queue.setBatchListener(result -> {
            if (closed || result.session() != controller.session()) return;
            batchResults.addLast(result);
            resultTimer.start();
        });
        resetAccount(null);
        tags.addActionListener(event -> settings.setOption(Option.DOWNLOAD_TAGS, tags.isSelected()));
        cover.addActionListener(event -> settings.setOption(Option.DOWNLOAD_COVER, cover.isSelected()));
        suggestions = new SearchSuggestions(link, settings, controller::session, this::lookupType,
                id -> controller.open(id, lookupType()), this::submitLookup);
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("control L"), "focus-search");
        getActionMap().put("focus-search", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                link.requestFocusInWindow();
                link.selectAll();
            }
        });
    }

    public void bindBackground(JFrame owner, Runnable exit, java.util.function.BooleanSupplier busy) {
        background = new DownloadBackground(owner, settings, queue, downloads, exit,
                () -> subscriptions.busy() || choosingBatch || busy.getAsBoolean());
        downloads.bind(background);
    }

    public boolean hideOnClose() { return background != null && background.hideOnClose(); }

    public void setLoginAction(Runnable action) { loginAction = action; }
    public void setShowDownloadsAction(Runnable action) { showDownloadsAction = action; }
    public void setShowMusicAction(Runnable action) { showMusicAction = action; }
    public void setTaskSuccessListener(Runnable listener) { taskSuccessListener = listener; }
    public boolean isBusy() {
        return controller.isBusy() || subscriptions.busy() || queue.hasPendingTasks() || choosingBatch || showingResult || !batchResults.isEmpty();
    }
    void taskSucceeded() { if (!closed) taskSuccessListener.run(); }
    public void setTaskCountListener(IntConsumer listener) {
        taskCountListener = listener;
        listener.accept(queue.tasks().size());
    }
    public JComponent downloadView() { return downloads; }

    public void setSession(LoginSession session) {
        if (closed) return;
        previewPlayer.stop();
        queue.manager.setSession(session);
        batchResults.clear();
        resultTimer.stop();
        for (var dialog : List.copyOf(dialogs)) dialog.dispose();
        controller.setSession(session);
        subscriptions.session(session);
    }

    private JPanel toolbar() {
        var bar = new JPanel(new BorderLayout(10, 0));
        bar.setBackground(DarkTheme.CHROME);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DarkTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(10, 20, 10, 20)
        ));

        single.setName("music.single");
        playlistLink.setName("music.playlist");
        albumLink.setName("music.album");
        artistLink.setName("music.artist");
        var segmented = UiStyle.segmentedGroup(single, playlistLink, albumLink, artistLink);
        for (var mode : new JToggleButton[]{single, playlistLink, albumLink, artistLink}) {
            mode.addItemListener(event -> {
                updateLinkType();
                if (!changingLookup && event.getStateChange() == ItemEvent.SELECTED
                        && !isDirectLinkInput(link.getText()) && !link.getText().isBlank()) {
                    submitLookup();
                }
            });
        }
        bar.add(segmented, BorderLayout.WEST);

        link.setName("music.link");
        link.setPreferredSize(new Dimension(0, 36));
        bar.add(link, BorderLayout.CENTER);

        export.setToolTipText("将完整歌单导出为 XLSX");
        export.addActionListener(event -> exportPlaylist());

        open.setPreferredSize(new Dimension(98, 36));
        open.setName("music.lookup");
        open.addActionListener(event -> submitLookup());
        link.addActionListener(event -> submitLookup());
        link.getDocument().addDocumentListener(new DocumentListener() {
            private void update() {
                var text = link.getText().strip();
                if (MusicLink.looksLikeLinkInput(text) && !text.toLowerCase(Locale.ROOT).contains("163cn.tv")) {
                    try {
                        selectLinkType(MusicLink.parse(text).type());
                    } catch (MusicException ignored) {
                    }
                }
                updateOpenButtonLabel();
            }
            @Override public void insertUpdate(DocumentEvent event) { update(); }
            @Override public void removeUpdate(DocumentEvent event) { update(); }
            @Override public void changedUpdate(DocumentEvent event) { update(); }
        });
        updateLinkType();

        bar.add(open, BorderLayout.EAST);
        return bar;
    }

    private static boolean isDirectLinkInput(String raw) {
        return MusicLink.looksLikeLinkInput(raw);
    }

    private void updateOpenButtonLabel() {
        open.setText(isDirectLinkInput(link.getText()) ? "打开链接" : "搜索");
    }

    private JToggleButton lookupButton(SearchType type) {
        return switch (type) {
            case SONG -> single;
            case PLAYLIST -> playlistLink;
            case ALBUM -> albumLink;
            case ARTIST -> artistLink;
        };
    }

    private SearchType lookupType() {
        if (artistLink.isSelected()) return SearchType.ARTIST;
        if (albumLink.isSelected()) return SearchType.ALBUM;
        return single.isSelected() ? SearchType.SONG : SearchType.PLAYLIST;
    }

    void selectLinkType(SearchType type) {
        changingLookup = true;
        try {
            lookupButton(type).setSelected(true);
        } finally {
            changingLookup = false;
        }
        updateLinkType();
    }

    private void submitLookup() {
        if (suggestions != null) suggestions.hide();
        var raw = link.getText().strip();
        if (MusicLink.looksLikeLinkInput(raw)) {
            controller.open(raw, lookupType());
        } else {
            settings.rememberSearch(lookupType(), raw);
            controller.search(raw, lookupType(), 0);
        }
    }

    private void updateLinkType() {
        if (suggestions != null) suggestions.hide();
        var type = lookupType();
        UiStyle.searchHint(link, switch (type) {
            case SONG -> "搜索歌曲、歌手，或粘贴分享口令 / 网易云链接 / #ID";
            case PLAYLIST -> "搜索歌单关键词，或粘贴歌单分享口令 / 链接 / #ID";
            case ALBUM -> "搜索专辑关键词，或粘贴专辑分享口令 / 链接 / #ID";
            case ARTIST -> "搜索歌手姓名，或粘贴歌手主页链接 / #ID";
        });
        updateOpenButtonLabel();
    }

    private JPanel sidebar() {
        var side = new JPanel(new BorderLayout(0, 10));
        side.setBackground(DarkTheme.CHROME);
        side.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 0, 1, DarkTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(14, 12, 12, 12)
        ));
        side.setMinimumSize(new Dimension(206, 160));

        var heading = new JPanel(new BorderLayout(0, 8));
        heading.setOpaque(false);
        var caption = new JPanel(new BorderLayout());
        caption.setOpaque(false);
        var label = new JLabel("我的歌单");
        label.setFont(label.getFont().deriveFont(Font.BOLD, 12.5f));
        label.setForeground(DarkTheme.MUTED);
        caption.add(label, BorderLayout.CENTER);
        refresh.addActionListener(event -> controller.refresh());
        caption.add(refresh, BorderLayout.EAST);
        heading.add(caption, BorderLayout.NORTH);

        category.setPreferredSize(new Dimension(0, 34));
        UiStyle.comboBox(category);
        heading.add(category, BorderLayout.SOUTH);
        side.add(heading, BorderLayout.NORTH);

        playlistList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        playlistList.setFixedCellHeight(42);
        playlistList.setFixedCellWidth(1);
        playlistList.setBackground(DarkTheme.CHROME);
        playlistList.setCellRenderer(new PlaylistRenderer());
        playlistList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !changingList && playlistList.getSelectedValue() != null) {
                controller.loadPlaylist(playlistList.getSelectedValue());
            }
        });
        category.addActionListener(event -> filterPlaylists());
        var scroll = UiStyle.scrollPane(playlistList);
        scroll.getViewport().setBackground(DarkTheme.CHROME);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        side.add(scroll, BorderLayout.CENTER);

        var bottom = new JPanel(new BorderLayout(0, 8));
        bottom.setOpaque(false);
        libraryStatus.setForeground(DarkTheme.MUTED);
        libraryStatus.setFont(libraryStatus.getFont().deriveFont(12f));
        libraryStatus.putClientProperty("html.disable", Boolean.TRUE);
        bottom.add(libraryStatus, BorderLayout.NORTH);

        var importButton = UiStyle.button("导入歌单", UiIcons.importSheet());
        importButton.addActionListener(event -> importPlaylist());
        subscriptionsButton.setName("music.subscriptions");
        subscriptionsButton.addActionListener(e -> showDialog(subscriptions.dialog(SwingUtilities.getWindowAncestor(this))));
        bottom.add(subscriptionsButton, BorderLayout.CENTER);
        var library = UiStyle.button("曲库体检");
        library.setName("music.libraryCheck");
        library.addActionListener(e -> showDialog(new LibraryDialog(SwingUtilities.getWindowAncestor(this),
                outputDirectory(), queue.manager, controller.session())));
        var tools = new JPanel(new GridLayout(1, 2, 6, 0));
        tools.setOpaque(false);
        tools.add(importButton);
        tools.add(library);
        bottom.add(tools, BorderLayout.SOUTH);
        side.add(bottom, BorderLayout.SOUTH);
        return side;
    }

    private JPanel contentContainer() {
        rightCards.setBackground(DarkTheme.WINDOW);
        rightCards.add(createLoginPrompt(), "welcome");
        rightCards.add(createWorkspace(), "workspace");
        return rightCards;
    }

    private JPanel createLoginPrompt() {
        var outer = new JPanel(new GridBagLayout());
        outer.setBackground(DarkTheme.WINDOW);
        outer.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));

        var card = UiStyle.card(new GridBagLayout());
        var box = new JPanel();
        box.setOpaque(false);
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setBorder(BorderFactory.createEmptyBorder(38, 52, 38, 52));

        var iconLabel = new JLabel(UiIcons.loginPrompt(52));
        iconLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        box.add(iconLabel);
        box.add(Box.createVerticalStrut(16));

        var headline = new JLabel("登录网易云账号");
        headline.setFont(headline.getFont().deriveFont(Font.BOLD, 16f));
        headline.setForeground(DarkTheme.TEXT);
        headline.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 4));
        headline.setAlignmentX(Component.CENTER_ALIGNMENT);
        box.add(headline);
        box.add(Box.createVerticalStrut(6));

        var desc = new JLabel("扫码登录后即可同步个人歌单、搜索歌曲与专辑，并选择无损 / 母带音质下载");
        desc.setForeground(DarkTheme.MUTED);
        desc.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 4));
        desc.setAlignmentX(Component.CENTER_ALIGNMENT);
        box.add(desc);
        box.add(Box.createVerticalStrut(20));

        var actions = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        actions.setOpaque(false);
        actions.setAlignmentX(Component.CENTER_ALIGNMENT);
        var loginBtn = UiStyle.primaryButton("扫码登录", UiIcons.user());
        loginBtn.addActionListener(event -> loginAction.run());
        var importBtn = UiStyle.button("导入本地歌单", UiIcons.importSheet());
        importBtn.addActionListener(event -> importPlaylist());
        actions.add(loginBtn);
        actions.add(importBtn);
        box.add(actions);

        card.add(box);
        outer.add(card);
        return outer;
    }

    private JPanel createWorkspace() {
        var outer = new JPanel(new BorderLayout());
        outer.setBackground(DarkTheme.WINDOW);
        outer.setBorder(BorderFactory.createEmptyBorder(14, 18, 12, 18));

        var card = UiStyle.card(new BorderLayout());

        var topSection = new JPanel(new BorderLayout(0, 10));
        topSection.setOpaque(false);
        topSection.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DarkTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(14, 16, 12, 16)
        ));

        var heading = new JPanel(new BorderLayout(16, 0));
        heading.setOpaque(false);
        var names = new JPanel(new BorderLayout(0, 3));
        names.setOpaque(false);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 17f));
        title.putClientProperty("html.disable", Boolean.TRUE);
        names.add(title, BorderLayout.NORTH);
        status.setForeground(DarkTheme.MUTED);
        status.setFont(status.getFont().deriveFont(12.5f));
        status.putClientProperty("html.disable", Boolean.TRUE);
        names.add(status, BorderLayout.SOUTH);
        heading.add(names, BorderLayout.CENTER);

        filter.setPreferredSize(new Dimension(224, 34));
        filterArea.setOpaque(false);
        filterArea.add(filter);
        heading.add(filterArea, BorderLayout.EAST);
        topSection.add(heading, BorderLayout.NORTH);

        var actionRow = new JPanel(new BorderLayout(12, 0));
        actionRow.setOpaque(false);

        var leftActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftActions.setOpaque(false);
        downloadAll.setName("music.downloadAll");
        downloadSelected.setName("music.downloadSelected");
        downloadAll.setToolTipText("下载当前完整歌单");
        downloadSelected.setToolTipText("下载选中的歌曲");
        downloadAll.addActionListener(event -> chooseBatch(true));
        downloadSelected.addActionListener(event -> chooseBatch(false));

        returnPlaylist.addActionListener(event -> {
            var previous = returnView;
            if (previous == null) return;
            controller.clearSongs();
            restoreView(previous);
        });
        returnResults.addActionListener(event -> {
            var previous = returnSearch;
            if (previous == null) return;
            controller.clearSongs();
            restoreView(previous);
        });
        returnPlaylist.setVisible(false);
        returnResults.setVisible(false);
        artistModeBar.setVisible(false);

        artistTopMode.addItemListener(event -> {
            if (!changingArtistMode && event.getStateChange() == ItemEvent.SELECTED && currentArtist != null) {
                showArtist(currentArtist, returnSearch);
            }
        });
        artistAlbumsMode.addItemListener(event -> {
            if (!changingArtistMode && event.getStateChange() == ItemEvent.SELECTED && currentArtist != null) {
                controller.loadArtistAlbums(currentArtist, 0, returnSearch);
            }
        });

        leftActions.add(returnResults);
        leftActions.add(returnPlaylist);
        leftActions.add(artistModeBar);
        leftActions.add(downloadAll);
        leftActions.add(downloadSelected);
        leftActions.add(export);
        actionRow.add(leftActions, BorderLayout.WEST);

        selectionSummaryWrap.setOpaque(false);
        selectedCount.setForeground(DarkTheme.MUTED);
        selectedCount.setFont(selectedCount.getFont().deriveFont(12.5f));
        selectedCount.setName("music.selectedCount");
        invertSongs.setName("music.invertSelection");
        invertSongs.addActionListener(event -> selectSongs(true));
        selectionSummaryWrap.add(selectedCount);
        selectionSummaryWrap.add(invertSongs);
        actionRow.add(selectionSummaryWrap, BorderLayout.EAST);

        topSection.add(actionRow, BorderLayout.SOUTH);
        card.add(topSection, BorderLayout.NORTH);

        configureSongTable();
        configureCollectionTable();
        songScroll.getViewport().setBackground(DarkTheme.SURFACE);
        collectionScroll.getViewport().setBackground(DarkTheme.SURFACE);
        resultTables.setOpaque(false);
        resultTables.add(songScroll, "songs");
        resultTables.add(collectionScroll, "playlists");
        card.add(resultTables, BorderLayout.CENTER);

        previousPage.setName("music.previousPage");
        nextPage.setName("music.nextPage");
        previousPage.addActionListener(event -> changeSearchPage(-1));
        nextPage.addActionListener(event -> changeSearchPage(1));
        pageRange.setForeground(DarkTheme.MUTED);
        pageNumber.setForeground(DarkTheme.MUTED);

        pagination.setOpaque(false);
        pagination.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, DarkTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(8, 16, 8, 16)
        ));
        pagination.add(pageRange, BorderLayout.WEST);
        var pageControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        pageControls.setOpaque(false);
        pageControls.add(previousPage);
        pageControls.add(pageNumber);
        pageControls.add(nextPage);
        pagination.add(pageControls, BorderLayout.EAST);
        pagination.setVisible(false);
        card.add(pagination, BorderLayout.SOUTH);

        outer.add(card, BorderLayout.CENTER);
        return outer;
    }

    private void updateRightCardVisibility() {
        boolean showWelcome = controller.session() == null && currentContent == null
                && searchResult == null && currentArtist == null;
        ((CardLayout) rightCards.getLayout()).show(rightCards, showWelcome ? "welcome" : "workspace");
    }

    private void configureCollectionTable() {
        UiStyle.table(searchCollectionTable, 54);
        searchCollectionTable.setName("music.searchCollections");
        var columns = searchCollectionTable.getColumnModel();
        columns.getColumn(0).setMaxWidth(58);
        columns.getColumn(1).setPreferredWidth(310);
        columns.getColumn(2).setPreferredWidth(150);
        columns.getColumn(3).setMinWidth(70);
        columns.getColumn(3).setMaxWidth(84);
        columns.getColumn(4).setMinWidth(48);
        columns.getColumn(4).setMaxWidth(56);
        var action = new RowAction(this::openSearchCollection, UiIcons.chevronRight(), "打开歌曲列表");
        columns.getColumn(4).setCellRenderer(action);
        columns.getColumn(4).setCellEditor(action);
        searchCollectionTable.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() != 2 || !searchCollectionTable.isEnabled()) return;
                int row = searchCollectionTable.rowAtPoint(event.getPoint());
                if (row >= 0 && searchCollectionTable.columnAtPoint(event.getPoint()) != 4) {
                    openSearchCollection(row);
                }
            }
        });
        searchCollectionTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke("ENTER"), "open-collection");
        searchCollectionTable.getActionMap().put("open-collection", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                int row = searchCollectionTable.getSelectedRow();
                if (row >= 0 && searchCollectionTable.isEnabled()) openSearchCollection(row);
            }
        });
    }

    private void changeSearchPage(int direction) {
        if (searchResult == null || songsLoading) return;
        if (direction < 0 && searchResult.offset() == 0 || direction > 0 && !searchResult.hasMore()) return;
        int nextOffset = Math.max(0, searchResult.offset() + direction * searchResult.limit());
        if (currentArtist != null && showingArtistAlbums) {
            controller.loadArtistAlbums(currentArtist, nextOffset, returnSearch);
        } else {
            controller.search(searchResult.query(), searchResult.type(), nextOffset);
        }
    }

    private void openSearchCollection(int row) {
        if (songsLoading || searchResult == null || searchResult.type() == SearchType.SONG
                || row < 0 || row >= searchCollections.getRowCount()) return;
        controller.openSearchCollection(searchCollections.id(row), searchResult.type());
    }

    private JPanel destination() {
        var bar = new JPanel(new BorderLayout(12, 0));
        bar.setBackground(DarkTheme.CHROME);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, DarkTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(10, 20, 10, 20)
        ));
        var path = new JPanel(new BorderLayout(10, 0));
        path.setOpaque(false);
        var caption = new JLabel("保存到");
        caption.setForeground(DarkTheme.MUTED);
        path.add(caption, BorderLayout.WEST);
        output.setEditable(false);
        output.setOpaque(false);
        output.setBorder(BorderFactory.createEmptyBorder());
        output.setForeground(DarkTheme.TEXT);
        output.setToolTipText(output.getText());
        path.add(output, BorderLayout.CENTER);
        bar.add(path, BorderLayout.CENTER);

        var browse = UiStyle.button("更改目录", UiIcons.folder());
        browse.addActionListener(event -> selectDirectory());
        var settingsBtn = UiStyle.button("输出设置", UiIcons.settings());
        var menu = new JPopupMenu();
        tags.setBorder(BorderFactory.createEmptyBorder(7, 12, 7, 12));
        cover.setBorder(BorderFactory.createEmptyBorder(7, 12, 7, 12));
        menu.add(tags);
        menu.add(cover);
        settingsBtn.addActionListener(event -> menu.show(settingsBtn,
                settingsBtn.getWidth() - menu.getPreferredSize().width, -menu.getPreferredSize().height - 4));

        previewBar.setTargetHeight(Math.max(32, browse.getPreferredSize().height));
        previewBar.setVisible(false);

        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(previewBar);
        actions.add(browse);
        actions.add(settingsBtn);
        bar.add(actions, BorderLayout.EAST);
        return bar;
    }

    private void updatePreviewState(AudioPreviewPlayer.Snapshot snap) {
        if (closed) return;
        switch (snap.state()) {
            case IDLE -> {
                previewAnimTimer.stop();
                previewBar.setVisible(false);
                previewBar.revalidate();
            }
            case LOADING, PLAYING -> {
                previewBar.updateSnapshot(snap, previewAnimPhase);
                if (!previewBar.isVisible()) {
                    previewBar.setVisible(true);
                }
                previewBar.revalidate();
                previewBar.repaint();
                if (!previewAnimTimer.isRunning()) {
                    previewAnimTimer.start();
                }
            }
            case ERROR -> {
                previewAnimTimer.stop();
                previewBar.setVisible(false);
                previewBar.revalidate();
                showStatus("试听失败：" + snap.message());
            }
        }
        songTable.repaint();
    }

    private void tickPreviewAnimation() {
        if (closed || !previewBar.isVisible()) {
            previewAnimTimer.stop();
            return;
        }
        previewAnimPhase += 0.34;
        previewBar.updateAnimation(previewAnimPhase);
        var active = previewPlayer.playingSong();
        if (active == null) return;
        int viewCol = songTable.convertColumnIndexToView(1);
        if (viewCol < 0) return;
        for (int viewRow = 0; viewRow < songTable.getRowCount(); viewRow++) {
            if (songs.song(songTable.convertRowIndexToModel(viewRow)).id() == active.id()) {
                songTable.repaint(songTable.getCellRect(viewRow, viewCol, false));
                break;
            }
        }
    }

    private static String elideText(String text, int max) {
        return text == null || text.length() <= max ? (text == null ? "" : text) : text.substring(0, max - 1) + "…";
    }

    private void configureSongTable() {
        UiStyle.table(songTable, 54);
        songTable.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        songTable.getSelectionModel().addListSelectionListener(event -> {
            if (event.getValueIsAdjusting() || changingSongSelection) return;
            var checked = songs.checkedSongs().stream().map(Song::id).collect(java.util.stream.Collectors.toSet());
            for (int row = 0; row < songTable.getRowCount(); row++) checked.remove(songs.song(songTable.convertRowIndexToModel(row)).id());
            for (int row : songTable.getSelectedRows()) checked.add(songs.song(songTable.convertRowIndexToModel(row)).id());
            songs.setChecked(checked);
            songTable.getTableHeader().repaint();
            updateBatchActions();
        });
        songs.addTableModelListener(event -> {
            if (!changingSongSelection && event.getColumn() == 0) {
                syncSongSelection();
                songTable.getTableHeader().repaint();
                updateBatchActions();
            }
        });
        songTable.setName("music.songs");
        songTable.setRowSorter(sorter);
        songTable.setDefaultRenderer(Song.class, new SongRenderer());

        var columns = songTable.getColumnModel();
        columns.getColumn(0).setMinWidth(44);
        columns.getColumn(0).setMaxWidth(44);
        columns.getColumn(1).setMaxWidth(52);
        columns.getColumn(1).setCellRenderer(new TrackIndexRenderer());
        columns.getColumn(2).setPreferredWidth(290);
        columns.getColumn(3).setPreferredWidth(210);
        columns.getColumn(4).setMinWidth(62);
        columns.getColumn(4).setMaxWidth(72);
        columns.getColumn(5).setMinWidth(48);
        columns.getColumn(5).setMaxWidth(54);

        UiStyle.installHeaderCheckBox(
                songTable,
                0,
                this::allSongsChecked,
                () -> !closed && !songsLoading && !choosingBatch && songs.getRowCount() > 0,
                this::toggleAllSongs
        );

        var action = new RowAction(row -> chooseQuality(songs.song(row)));
        columns.getColumn(5).setCellRenderer(action);
        columns.getColumn(5).setCellEditor(action);
        sorter.setSortable(0, false);
        sorter.setSortable(5, false);
        sorter.setComparator(2, Comparator.comparing(Song::title, String.CASE_INSENSITIVE_ORDER));

        filter.getDocument().addDocumentListener(new DocumentListener() {
            private void update() {
                var query = filter.getText().strip().toLowerCase(Locale.ROOT);
                changingSongSelection = true;
                try {
                    sorter.setRowFilter(query.isEmpty() ? null : new RowFilter<>() {
                        @Override public boolean include(Entry<? extends MusicTableModel, ? extends Integer> entry) {
                            var song = songs.song(entry.getIdentifier());
                            return (song.title() + " " + song.artistText() + " " + song.album())
                                    .toLowerCase(Locale.ROOT).contains(query);
                        }
                    });
                } finally {
                    changingSongSelection = false;
                }
                syncSongSelection();
                songTable.getTableHeader().repaint();
                updateBatchActions();
            }
            @Override public void insertUpdate(DocumentEvent event) { update(); }
            @Override public void removeUpdate(DocumentEvent event) { update(); }
            @Override public void changedUpdate(DocumentEvent event) { update(); }
        });

        songTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke("ENTER"), "download-song");
        songTable.getActionMap().put("download-song", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                var selected = songs.checkedSongs();
                if (selected.size() > 1) chooseBatch(false);
                else if (!selected.isEmpty()) chooseQuality(selected.get(0));
            }
        });
        songTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("control A"), "select-all-songs");
        songTable.getActionMap().put("select-all-songs", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { selectSongs(false); }
        });
        songTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("SPACE"), "toggle-song");
        songTable.getActionMap().put("toggle-song", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                int row = songTable.getSelectionModel().getLeadSelectionIndex();
                if (!songTable.isEnabled() || row < 0 || row >= songTable.getRowCount()) return;
                int model = songTable.convertRowIndexToModel(row);
                songs.setValueAt(!songs.checked(model), model, 0);
            }
        });
        installSongContextMenu();
    }

    private void installSongContextMenu() {
        songTable.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                if (!SwingUtilities.isLeftMouseButton(event) || event.getClickCount() != 2) return;
                if (!songTable.isEnabled() || songsLoading || choosingBatch) return;
                int viewRow = songTable.rowAtPoint(event.getPoint());
                int viewCol = songTable.columnAtPoint(event.getPoint());
                if (viewRow < 0 || viewRow >= songTable.getRowCount() || viewCol < 0) return;
                int modelCol = songTable.convertColumnIndexToModel(viewCol);
                if (modelCol == 0 || modelCol == 5) return;
                var song = songs.song(songTable.convertRowIndexToModel(viewRow));
                if (song.id() > 0) {
                    previewPlayer.toggle(controller.session(), song);
                }
            }

            @Override public void mousePressed(MouseEvent event) { maybeShowMenu(event); }
            @Override public void mouseReleased(MouseEvent event) { maybeShowMenu(event); }

            private void maybeShowMenu(MouseEvent event) {
                if (!event.isPopupTrigger() || !songTable.isEnabled()) return;
                int viewRow = songTable.rowAtPoint(event.getPoint());
                if (viewRow < 0 || viewRow >= songTable.getRowCount()) return;
                int modelRow = songTable.convertRowIndexToModel(viewRow);
                var song = songs.song(modelRow);

                var menu = new JPopupMenu();
                boolean playingThis = previewPlayer.isPlaying(song.id());
                var previewItem = new JMenuItem(playingThis ? "停止试听" : "试听歌曲",
                        playingThis ? UiIcons.stop() : UiIcons.play());
                previewItem.setEnabled(controller.session() != null && song.id() > 0);
                previewItem.addActionListener(e -> previewPlayer.toggle(controller.session(), song));
                menu.add(previewItem);

                var dlItem = new JMenuItem("单曲下载…", UiIcons.download());
                dlItem.setEnabled(controller.session() != null && song.id() > 0);
                dlItem.addActionListener(e -> chooseQuality(song));
                menu.add(dlItem);

                menu.addSeparator();

                var openAlbum = new JMenuItem("打开所属专辑" + (song.album().isBlank() ? "" : "（" + elideText(song.album(), 16) + "）"));
                openAlbum.setEnabled(controller.session() != null && song.albumId() > 0);
                openAlbum.addActionListener(e -> controller.openAlbumFromContext(song.albumId(), captureView()));
                menu.add(openAlbum);

                var primaryArtist = song.artists().isEmpty() ? "" : song.artists().get(0);
                var searchArtist = new JMenuItem("搜索歌手" + (primaryArtist.isBlank() ? "" : "：" + elideText(primaryArtist, 14)));
                searchArtist.setEnabled(controller.session() != null && !primaryArtist.isBlank());
                searchArtist.addActionListener(e -> {
                    selectLinkType(SearchType.ARTIST);
                    link.setText(primaryArtist);
                    settings.rememberSearch(SearchType.ARTIST, primaryArtist);
                    controller.search(primaryArtist, SearchType.ARTIST, 0);
                });
                menu.add(searchArtist);

                menu.addSeparator();

                var copyLink = new JMenuItem("复制歌曲链接");
                copyLink.setEnabled(song.id() > 0);
                copyLink.addActionListener(e -> {
                    var cleanUrl = "https://music.163.com/song?id=" + song.id();
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(cleanUrl), null);
                    showStatus("已复制歌曲链接：" + cleanUrl);
                });
                menu.add(copyLink);

                menu.show(event.getComponent(), event.getX(), event.getY());
            }
        });
    }

    private boolean allSongsChecked() {
        return songs.getRowCount() > 0 && songs.checkedSongs().size() == songs.getRowCount();
    }

    private void toggleAllSongs() {
        if (closed || songsLoading || choosingBatch || !songTable.isEnabled()) return;
        if (songTable.isEditing()) songTable.getCellEditor().stopCellEditing();
        if (allSongsChecked()) {
            songs.setChecked(List.of());
        } else {
            selectSongs(false);
        }
    }

    private void setSongs(List<Song> values, int offset) {
        changingSongSelection = true;
        try {
            songs.setSongs(values, offset);
        } finally {
            changingSongSelection = false;
        }
        songTable.getTableHeader().repaint();
    }

    private void selectSongs(boolean invert) {
        if (closed || songsLoading || choosingBatch || !songTable.isEnabled()) return;
        if (songTable.isEditing()) songTable.getCellEditor().stopCellEditing();
        var ids = new ArrayList<Long>();
        for (int row = 0; row < songs.getRowCount(); row++) {
            if (!invert || !songs.checked(row)) ids.add(songs.song(row).id());
        }
        songs.setChecked(ids);
        songTable.getTableHeader().repaint();
    }

    private void syncSongSelection() {
        changingSongSelection = true;
        var selection = songTable.getSelectionModel();
        int anchor = selection.getAnchorSelectionIndex();
        int lead = selection.getLeadSelectionIndex();
        try {
            selection.setValueIsAdjusting(true);
            selection.clearSelection();
            for (int row = 0; row < songTable.getRowCount(); row++) {
                if (songs.checked(songTable.convertRowIndexToModel(row))) {
                    selection.addSelectionInterval(row, row);
                }
            }
            selection.setAnchorSelectionIndex(anchor);
            ((DefaultListSelectionModel) selection).moveLeadSelectionIndex(lead);
        } finally {
            selection.setValueIsAdjusting(false);
            changingSongSelection = false;
        }
    }

    private Path outputDirectory() { return Path.of(output.getText()).toAbsolutePath().normalize(); }

    private Path defaultDownloadDirectory() {
        return settings.directory(Directory.DOWNLOAD_OUTPUT, Path.of(System.getProperty("user.home"), "Music", "NCM Breaker"));
    }

    private void setOutputDirectory(Path directory) {
        output.setText(directory.toString());
        output.setToolTipText(output.getText());
        output.setCaretPosition(0);
    }

    private void chooseQuality(Song song) {
        var source = retrySource != null ? retrySource : currentContent == null ? null : DownloadManager.Source.forPlaylist(currentContent);
        var collection = source == null ? "" : source.playlist() == null ? source.name() : PlaylistWorkbook.baseName(source.playlist());
        int index = 1;
        if (source != null) for (int i = 0; i < source.songs().size(); i++) {
            if (source.songs().get(i).id() == song.id()) { index = i + 1; break; }
        }
        var directory = retryDestination == null ? outputDirectory() : retryDestination.baseDirectory();
        chooseQuality(song, new OutputPlanner.Context(directory, collection, index, null, null), settings.processing(false));
    }

    private void chooseQuality(Song song, OutputPlanner.Context context, ProcessingOptions options) {
        var session = controller.session();
        if (session == null || session.account() == null) {
            showStatus("请先登录网易云账号");
            loginAction.run();
            return;
        }
        var dialog = new QualityDialog(SwingUtilities.getWindowAncestor(this), session, song, context, options, settings, queue.manager, selection -> {
            if (closed || controller.session() != session) return;
            tags.setSelected(selection.options().tags());
            cover.setSelected(selection.options().cover());
            setOutputDirectory(selection.directory());
            boolean added = selection.existing() == null
                    ? queue.add(session, selection.song(), selection.quality(), selection.context(), selection.options(), selection.metadata(), selection.processing(), selection.bytes())
                    : queue.manager.useExisting(session, selection.song(), selection.quality(), selection.context(), selection.options(), selection.metadata(), selection.existing());
            showStatus((added ? selection.existing() == null ? "已加入下载任务：" : "已使用已有文件：" : "下载任务已存在：")
                    + selection.song().title() + "（" + selection.quality() + "）");
            showDownloadsAction.run();
        });
        showDialog(dialog);
    }

    private void chooseBatch(boolean entirePlaylist) {
        var session = controller.session();
        var content = currentSource();
        if (closed || choosingBatch || songsLoading || content == null) return;
        if (session == null || session.account() == null) {
            showStatus("请先登录网易云账号");
            loginAction.run();
            return;
        }
        if (songTable.isEditing()) songTable.getCellEditor().stopCellEditing();
        var selected = entirePlaylist ? content.songs() : songs.checkedSongs();
        var unique = new LinkedHashMap<Long, Song>();
        for (var song : selected) unique.putIfAbsent(song.id(), song);
        var order = content.songs().stream().filter(song -> unique.containsKey(song.id())).toList();
        var snapshot = List.copyOf(unique.values());
        if (snapshot.isEmpty()) return;
        var original = retrySource == null ? content : retrySource;
        var origin = returnView == null ? captureView() : returnView;
        var destination = retryDestination == null
                ? DownloadManager.Destination.forSource(outputDirectory(), settings.option(Option.PLAYLIST_DIRECTORIES), original)
                : retryDestination;
        choosingBatch = true;
        updateBatchActions();
        try {
            var dialog = new BatchDownloadDialog(SwingUtilities.getWindowAncestor(this), content, snapshot, order,
                    original, settings, session, destination, queue.manager, selection -> {
                if (closed || controller.session() != session) return;
                settings.setBatchPreferences(selection.quality(), original.playlist() == null
                        ? settings.option(Option.PLAYLIST_DIRECTORIES) : selection.destination().byPlaylist());
                if (returnView == origin) retryDestination = selection.destination();
                tags.setSelected(selection.options().tags());
                cover.setSelected(selection.options().cover());
                setOutputDirectory(selection.destination().baseDirectory());
                var batch = new DownloadManager.Batch(session, content, original, selection.destination(), selection.options(), order,
                        selection.metadata(), selection.processing(), selection.allowFallback(), selection.floor());
                batchViews.put(batch.id, origin);
                batch.existing.putAll(selection.existing());
                queue.addBatch(batch, selection.songs(), selection.quality(), selection.sizes());
                showStatus(batch.tasks.isEmpty() ? batch.existing.isEmpty() ? "歌曲已在下载队列，未重复加入" : "已使用 " + batch.existing.size() + " 首已有文件"
                        : "已加入 " + batch.tasks.size() + " 首歌曲"
                        + (batch.skipped == 0 ? "" : "，另有 " + batch.skipped + " 首已在下载队列"));
                showDownloadsAction.run();
            });
            showDialog(dialog);
        } finally {
            choosingBatch = false;
            updateBatchActions();
        }
    }

    private void updateBatchActions() {
        var content = currentSource();
        boolean available = !closed && !songsLoading && !choosingBatch && controller.session() != null
                && content != null && !content.songs().isEmpty();
        boolean hasCurrentCollection = currentContent != null;
        artistModeBar.setVisible(currentArtist != null);
        downloadAll.setVisible(hasCurrentCollection && !showingArtistAlbums);
        var type = currentContent == null ? CollectionType.PLAYLIST : currentContent.type();
        downloadAll.setText(returnView == null || retrySource == null ? "下载全部" : "重试全部");
        downloadAll.setToolTipText(returnView == null || retrySource == null ? "下载当前完整" + type : "重新下载本次失败的歌曲");
        downloadAll.setEnabled(available);

        int count = songs.checkedSongs().size();
        boolean songView = !showingArtistAlbums && (searchResult == null || searchResult.type() == SearchType.SONG);
        downloadSelected.setVisible(songView);
        selectionSummaryWrap.setVisible(songView);

        if (!hasCurrentCollection) {
            UiStyle.primary(downloadSelected);
            downloadSelected.setIcon(UiIcons.download());
        } else {
            UiStyle.button(downloadSelected);
            downloadSelected.setIcon(null);
        }

        boolean selectable = !closed && !songsLoading && !choosingBatch && songs.getRowCount() > 0;
        invertSongs.setEnabled(selectable);
        invertSongs.setToolTipText(searchResult == null ? "反选当前歌单中的歌曲" : "反选当前页中的歌曲");
        int hidden = count - songTable.getSelectedRowCount();
        selectedCount.setText("已选 " + count + " / " + songs.getRowCount() + " 首" + (hidden > 0 ? "（筛选外 " + hidden + " 首）" : ""));
        downloadSelected.setText(count > 0 ? "下载所选 (" + count + ")" : "下载所选");
        downloadSelected.setEnabled(available && count > 0);
        downloadSelected.setToolTipText(count > 0 ? "下载选中的 " + count + " 首歌曲" : "下载选中的歌曲");

        returnPlaylist.setVisible(returnView != null);
        var originalType = returnView != null && returnView.artist() != null ? "歌手页"
                : returnView != null && returnView.content() != null ? returnView.content().type().toString() : "歌单";
        returnPlaylist.setText(returnView != null && returnView.search() != null && returnView.artist() == null
                ? "返回搜索结果" : "返回原" + originalType);
        returnPlaylist.setEnabled(!songsLoading);
        returnResults.setVisible(returnSearch != null && returnView == null);
        returnResults.setEnabled(!songsLoading);
    }

    private DownloadManager.Source currentSource() {
        if (searchResult != null) return searchResult.type() == SearchType.SONG
                ? DownloadManager.Source.forSearch(searchResult) : null;
        return currentContent == null ? null : DownloadManager.Source.forPlaylist(currentContent);
    }

    private void showDialog(JDialog dialog) {
        dialogs.add(dialog);
        try { dialog.setVisible(true); }
        finally { dialogs.remove(dialog); dialog.dispose(); }
    }

    private void showNextBatchResult() {
        if (closed || batchResults.isEmpty()) { resultTimer.stop(); return; }
        if (showingResult || !dialogs.isEmpty()) return;
        var owner = SwingUtilities.getWindowAncestor(this);
        if (owner == null || !owner.isShowing()) return;
        for (var window : Window.getWindows()) {
            if (window instanceof Dialog && window.isShowing()) return;
        }
        var result = batchResults.removeFirst();
        if (result.session() != controller.session()) return;
        showingResult = true;
        try {
            var dialog = new BatchResultDialog(owner, result);
            showDialog(dialog);
            if (dialog.showFailures() && !closed && result.session() == controller.session()) showFailedPlaylist(result);
        } finally { showingResult = false; }
    }

    private void showFailedPlaylist(DownloadManager.BatchResult result) {
        controller.clearSongs();
        var failed = result.failedSongs();
        var playlist = new Playlist(0, "失败歌曲：" + result.original().name(), failed.size(), "", Category.CREATED);
        var type = result.original().playlist() == null ? CollectionType.PLAYLIST : result.original().playlist().type();
        showContent(new PlaylistContent(playlist, failed, failed.size(), type));
        returnView = batchViews.get(result.batchId());
        retrySource = result.original();
        retryDestination = result.destination();
        setOutputDirectory(retryDestination.baseDirectory());
        updateBatchActions();
        showMusicAction.run();
    }

    private void importPlaylist() {
        var chooser = new JFileChooser(settings.chooserDirectory(Directory.PLAYLIST_IMPORT, null));
        chooser.setDialogTitle("导入歌单");
        chooser.setFileFilter(new FileNameExtensionFilter("Excel 歌单 (*.xlsx)", "xlsx"));
        chooser.setAcceptAllFileFilterUsed(false);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            settings.setDirectory(Directory.PLAYLIST_IMPORT, chooser.getSelectedFile().toPath().toAbsolutePath().getParent());
            controller.importFile(chooser.getSelectedFile().toPath());
        }
    }

    private void exportPlaylist() {
        var content = currentContent;
        if (content == null || content.type() == CollectionType.ALBUM || songsLoading || exporting) return;
        var chooser = new JFileChooser(settings.chooserDirectory(Directory.PLAYLIST_EXPORT, outputDirectory()));
        chooser.setDialogTitle("导出歌单");
        chooser.setFileFilter(new FileNameExtensionFilter("Excel 歌单 (*.xlsx)", "xlsx"));
        chooser.setAcceptAllFileFilterUsed(false);
        chooser.setSelectedFile(new java.io.File(chooser.getCurrentDirectory(), PlaylistWorkbook.fileName(content)));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        var path = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
        if (!path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            path = path.resolveSibling(path.getFileName() + ".xlsx");
        }
        boolean overwrite = Files.exists(path);
        if (overwrite && JOptionPane.showConfirmDialog(this, "文件已存在，是否覆盖？\n" + path,
                "导出歌单", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) return;
        settings.setDirectory(Directory.PLAYLIST_EXPORT, path.getParent());
        controller.exportFile(path, content, overwrite);
    }

    void exporting(boolean value) {
        exporting = value;
        updateExport();
        if (value) showStatus("正在导出歌单");
    }

    private void updateExport() {
        boolean nonPlaylist = currentContent != null && currentContent.type() != CollectionType.PLAYLIST;
        export.setVisible(searchResult == null && !showingArtistAlbums && !nonPlaylist);
        export.setEnabled(!closed && !exporting && !songsLoading && currentContent != null && !nonPlaylist);
    }

    private void selectDirectory() {
        var chooser = new JFileChooser(AppSettingsStore.existingDirectory(outputDirectory()));
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("选择保存目录");
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            var directory = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
            setOutputDirectory(directory);
            settings.setDirectory(Directory.DOWNLOAD_OUTPUT, directory);
            if (retryDestination != null) {
                retryDestination = DownloadManager.Destination.forSource(directory, retryDestination.byPlaylist(), retrySource);
            }
        }
    }

    void resetAccount(LoginSession.Account value) {
        viewGeneration++;
        currentContent = null;
        searchResult = null;
        currentArtist = null;
        showingArtistAlbums = false;
        returnSearch = null;
        returnView = null;
        retrySource = null;
        retryDestination = null;
        setOutputDirectory(defaultDownloadDirectory());
        songsLoading = false;
        updateExport();
        playlists = List.of();
        changingList = true;
        playlistModel.clear();
        changingList = false;
        if (songTable.isEditing()) songTable.getCellEditor().cancelCellEditing();
        setSongs(List.of(), 0);
        if (searchCollectionTable.isEditing()) searchCollectionTable.getCellEditor().cancelCellEditing();
        searchCollections.setResult(null);
        ((CardLayout) resultTables.getLayout()).show(resultTables, "songs");
        pagination.setVisible(false);
        filterArea.setVisible(true);
        title.setText("音乐下载");
        accountName = value == null ? "" : value.nickname();
        open.setEnabled(value != null);
        refresh.setEnabled(value != null);
        category.setEnabled(value != null);
        subscriptionsButton.setEnabled(value != null);
        showStatus(value == null ? "请先登录网易云账号" : "正在读取我的歌单…");
        libraryStatus.setText(value == null ? "未登录" : " ");
        libraryStatus.setToolTipText(null);
        songTable.setEnabled(true);
        searchCollectionTable.setEnabled(true);
        downloads.setSignedIn(value != null);
        updateBatchActions();
        updateRightCardVisibility();
    }

    void libraryLoading(boolean loading) {
        refresh.setEnabled(!loading && controller.session() != null);
        if (loading) {
            libraryStatus.setText("正在读取歌单…");
            if (currentContent == null && searchResult == null && !songsLoading) showStatus("正在读取我的歌单…");
        }
    }

    void showLibraryError(String message) {
        libraryStatus.setText("歌单读取失败");
        libraryStatus.setToolTipText(message);
        if (currentContent == null && searchResult == null && !songsLoading) showStatus(message);
    }

    void songsLoading(boolean loading) {
        songsLoading = loading;
        if (loading) {
            ((CardLayout) rightCards.getLayout()).show(rightCards, "workspace");
        }
        updateBatchActions();
        updateExport();
        if (songTable.isEditing()) songTable.getCellEditor().cancelCellEditing();
        if (searchCollectionTable.isEditing()) searchCollectionTable.getCellEditor().cancelCellEditing();
        songTable.setEnabled(!loading);
        searchCollectionTable.setEnabled(!loading);
        updatePagination();
        if (loading) showStatus("正在读取歌曲…");
    }

    void showStatus(String text) {
        status.setText(text);
        status.setToolTipText(text);
    }

    void showPlaylists(List<Playlist> playlists, boolean maySelect) {
        boolean select = maySelect && searchResult == null && returnView == null && returnSearch == null
                && (currentContent == null || playlistList.getSelectedValue() != null);
        this.playlists = List.copyOf(playlists);
        libraryStatus.setText("共 " + playlists.size() + " 个歌单");
        libraryStatus.setToolTipText(null);
        filterPlaylists(select);
    }

    private void filterPlaylists() {
        filterPlaylists(searchResult == null && returnSearch == null && returnView == null);
    }

    private void filterPlaylists(boolean selectPlaylist) {
        var previous = playlistList.getSelectedValue();
        var selectedCategory = (Category) category.getSelectedItem();
        changingList = true;
        playlistModel.clear();
        int selectedIndex = 0;
        for (var playlist : playlists) {
            if (selectedCategory == Category.ALL || playlist.category() == selectedCategory) {
                if (previous != null && playlist.id() == previous.id()) selectedIndex = playlistModel.size();
                playlistModel.addElement(playlist);
            }
        }
        changingList = false;
        if (!selectPlaylist) return;
        if (!playlistModel.isEmpty()) playlistList.setSelectedIndex(selectedIndex);
        else if (controller.session() != null) {
            controller.clearSongs();
            showContent(new PlaylistContent(new Playlist(0, selectedCategory.toString(), 0, "", selectedCategory), List.of(), 0));
            showStatus("此分类暂无歌单");
        }
    }

    void showContent(PlaylistContent content) {
        viewGeneration++;
        searchResult = null;
        currentArtist = null;
        showingArtistAlbums = false;
        returnSearch = null;
        returnView = null;
        retrySource = null;
        retryDestination = null;
        setOutputDirectory(defaultDownloadDirectory());
        setSongs(content.songs(), 0);
        sorter.setSortKeys(null);
        filter.setText("");
        searchCollections.setResult(null);
        ((CardLayout) resultTables.getLayout()).show(resultTables, "songs");
        filterArea.setVisible(true);
        pagination.setVisible(false);
        changingList = true;
        playlistList.clearSelection();
        for (int index = 0; index < playlistModel.size(); index++) {
            if (content.type() == CollectionType.PLAYLIST && playlistModel.get(index).id() == content.playlist().id()) {
                playlistList.setSelectedIndex(index);
                break;
            }
        }
        changingList = false;
        var playlist = content.type() != CollectionType.PLAYLIST ? content.playlist()
                : playlists.stream().filter(item -> item.id() == content.playlist().id()).findFirst().orElse(content.playlist());
        currentContent = new PlaylistContent(playlist, content.songs(), content.expectedCount(), content.type());
        updateRightCardVisibility();
        updateBatchActions();
        updateExport();
        title.setText(playlist.category() == Category.LIKED ? "喜欢的音乐" : playlist.name());
        title.setToolTipText(playlist.name());
        long missing = content.songs().stream().filter(song -> !song.detailAvailable()).count();
        var message = (accountName.isBlank() ? "" : accountName + "  ·  ") + content.songs().size() + " 首歌曲";
        if (content.expectedCount() != content.songs().size()) message += "，" + content.type() + "标记 " + content.expectedCount() + " 首";
        if (missing > 0) message += "，" + missing + " 首详情暂不可用";
        showStatus(message);
        revalidate();
        repaint();
    }

    void showArtist(ArtistProfile profile, MusicViewState previousSearch) {
        var playlist = new Playlist(profile.artist().id(), profile.artist().name(),
                profile.hotSongs().size(), profile.artist().coverUrl(), Category.CREATED);
        showContent(new PlaylistContent(playlist, profile.hotSongs(), profile.hotSongs().size(), CollectionType.ARTIST_TOP));
        currentArtist = profile;
        showingArtistAlbums = false;
        returnSearch = previousSearch;
        changingArtistMode = true;
        try { artistTopMode.setSelected(true); }
        finally { changingArtistMode = false; }
        title.setText(profile.artist().name());
        showStatus("歌手热门歌曲  ·  " + profile.hotSongs().size() + " 首"
                + (profile.artist().albumCount() > 0 ? "  ·  共 " + profile.artist().albumCount() + " 张专辑" : ""));
        updateBatchActions();
        updateExport();
    }

    void showArtistAlbums(ArtistProfile profile, SearchResult albums, MusicViewState previousSearch) {
        viewGeneration++;
        currentArtist = profile;
        showingArtistAlbums = true;
        currentContent = null;
        searchResult = albums;
        returnSearch = previousSearch;
        returnView = null;
        retrySource = null;
        retryDestination = null;
        changingArtistMode = true;
        try { artistAlbumsMode.setSelected(true); }
        finally { changingArtistMode = false; }
        if (songTable.isEditing()) songTable.getCellEditor().cancelCellEditing();
        if (searchCollectionTable.isEditing()) searchCollectionTable.getCellEditor().cancelCellEditing();
        setSongs(List.of(), 0);
        searchCollections.setResult(albums);
        for (int column = 0; column < searchCollections.getColumnCount(); column++) {
            searchCollectionTable.getColumnModel().getColumn(column).setHeaderValue(searchCollections.getColumnName(column));
        }
        searchCollectionTable.getTableHeader().repaint();
        searchCollectionTable.clearSelection();
        changingList = true;
        playlistList.clearSelection();
        changingList = false;
        ((CardLayout) resultTables.getLayout()).show(resultTables, "playlists");
        filterArea.setVisible(false);
        title.setText(profile.artist().name() + " · 专辑");
        title.setToolTipText(profile.artist().name());
        var countText = albums.total() < 0 ? "本页 " + albums.size() : "共 " + albums.total();
        showStatus(profile.artist().name() + "  ·  " + countText + " 张专辑");
        updateRightCardVisibility();
        updateBatchActions();
        updateExport();
        updatePagination();
        collectionScroll.getVerticalScrollBar().setValue(0);
        revalidate();
        repaint();
    }

    void showAlbumWithReturn(PlaylistContent albumContent, MusicViewState origin) {
        showContent(albumContent);
        returnView = origin;
        updateBatchActions();
    }

    void showSearchResults(SearchResult result) {
        viewGeneration++;
        currentContent = null;
        currentArtist = null;
        showingArtistAlbums = false;
        searchResult = result;
        returnSearch = null;
        returnView = null;
        retrySource = null;
        retryDestination = null;
        setOutputDirectory(defaultDownloadDirectory());
        if (songTable.isEditing()) songTable.getCellEditor().cancelCellEditing();
        if (searchCollectionTable.isEditing()) searchCollectionTable.getCellEditor().cancelCellEditing();
        filter.setText("");
        sorter.setSortKeys(null);
        setSongs(result.songs(), result.offset());
        searchCollections.setResult(result);
        for (int column = 0; column < searchCollections.getColumnCount(); column++) {
            searchCollectionTable.getColumnModel().getColumn(column).setHeaderValue(searchCollections.getColumnName(column));
        }
        searchCollectionTable.getTableHeader().repaint();
        songTable.clearSelection();
        searchCollectionTable.clearSelection();
        changingList = true;
        playlistList.clearSelection();
        changingList = false;
        boolean song = result.type() == SearchType.SONG;
        ((CardLayout) resultTables.getLayout()).show(resultTables, song ? "songs" : "playlists");
        filterArea.setVisible(false);
        title.setText(result.type() + "搜索");
        title.setToolTipText(result.query());
        var count = result.total() < 0 ? "本页 " + result.size() : "共 " + result.total();
        var unit = switch (result.type()) {
            case SONG -> " 首歌曲";
            case ALBUM -> " 张专辑";
            case ARTIST -> " 位歌手";
            case PLAYLIST -> " 个歌单";
        };
        showStatus("“" + result.query() + "”  ·  " + count + unit);
        if (result.size() == 0) showStatus("“" + result.query() + "”：没有找到匹配的搜索结果");
        updateRightCardVisibility();
        updateBatchActions();
        updateExport();
        updatePagination();
        songScroll.getVerticalScrollBar().setValue(0);
        collectionScroll.getVerticalScrollBar().setValue(0);
        revalidate();
        repaint();
    }

    void showSearchCollection(PlaylistContent content, MusicViewState previous) {
        showContent(content);
        if (previous != null && previous.artist() != null) {
            returnView = previous;
        } else {
            returnSearch = previous;
        }
        updateBatchActions();
    }

    private void updatePagination() {
        pagination.setVisible(searchResult != null);
        if (searchResult == null) return;
        var result = searchResult;
        int page = result.offset() / result.limit() + 1;
        pageNumber.setText(result.total() < 0 ? "第 " + page + " 页"
                : page + " / " + Math.max(page, (int) (((long) result.total() + result.limit() - 1) / result.limit())));
        pageRange.setText(result.size() == 0 ? "本页暂无结果"
                : "显示 " + (result.offset() + 1) + "–" + (result.offset() + result.size())
                + (result.total() >= 0 ? " / 共 " + result.total() : ""));
        previousPage.setEnabled(!songsLoading && result.offset() > 0);
        nextPage.setEnabled(!songsLoading && result.hasMore());
    }

    MusicViewState captureView() {
        var selected = songs.checkedSongs().stream().map(Song::id).toList();
        boolean collectionSearch = showingArtistAlbums || (searchResult != null && searchResult.type() != SearchType.SONG);
        int row = searchCollectionTable.getSelectedRow();
        long selectedCollection = collectionSearch && row >= 0 ? searchCollections.id(row) : 0;
        int scroll = (collectionSearch ? collectionScroll : songScroll).getVerticalScrollBar().getValue();
        return new MusicViewState(currentContent, searchResult, currentArtist, showingArtistAlbums, returnSearch, selected,
                new ArrayList<>(sorter.getSortKeys()), filter.getText(), scroll, selectedCollection,
                link.getText(), lookupType());
    }

    private void restoreView(MusicViewState previous) {
        if (previous.artist() != null) {
            if (previous.artistAlbumsMode() && previous.search() != null) {
                showArtistAlbums(previous.artist(), previous.search(), previous.returnSearch());
            } else {
                showArtist(previous.artist(), previous.returnSearch());
            }
        } else if (previous.search() != null) showSearchResults(previous.search());
        else if (previous.content() != null) showContent(previous.content());
        else return;
        returnSearch = previous.returnSearch();
        changingLookup = true;
        try {
            lookupButton(previous.inputType()).setSelected(true);
            link.setText(previous.input());
        } finally {
            changingLookup = false;
        }
        updateLinkType();
        filter.setText(previous.filter());
        sorter.setSortKeys(previous.sortKeys());
        songs.setChecked(previous.selectedSongs());
        for (int index = 0; index < searchCollections.getRowCount(); index++) {
            if (searchCollections.id(index) == previous.selectedCollection()) {
                searchCollectionTable.setRowSelectionInterval(index, index);
            }
        }
        updateBatchActions();
        long generation = viewGeneration;
        SwingUtilities.invokeLater(() -> {
            if (closed || generation != viewGeneration) return;
            var scroll = showingArtistAlbums || (searchResult != null && searchResult.type() != SearchType.SONG)
                    ? collectionScroll : songScroll;
            scroll.getVerticalScrollBar().setValue(previous.scroll());
        });
    }

    private static final class PlaylistRenderer extends JPanel implements ListCellRenderer<Playlist> {
        private final JLabel name = new JLabel();
        private final JLabel count = new JLabel();
        private boolean rowSelected;

        PlaylistRenderer() {
            super(new BorderLayout(8, 0));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
            name.putClientProperty("html.disable", Boolean.TRUE);
            count.setFont(count.getFont().deriveFont(11.5f));
            add(name, BorderLayout.CENTER);
            add(count, BorderLayout.EAST);
        }

        @Override
        protected void paintComponent(Graphics raw) {
            if (rowSelected) {
                var g = (Graphics2D) raw.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(DarkTheme.SELECTION);
                    g.fill(new RoundRectangle2D.Float(2, 2, getWidth() - 4, getHeight() - 4, 8, 8));
                    g.setColor(DarkTheme.SELECTION_BORDER);
                    g.draw(new RoundRectangle2D.Float(2, 2, getWidth() - 5, getHeight() - 5, 8, 8));
                } finally {
                    g.dispose();
                }
            }
            super.paintComponent(raw);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Playlist> list,
                Playlist value, int index, boolean selected, boolean focus) {
            this.rowSelected = selected;
            name.setText(value.category() == Category.LIKED ? "喜欢的音乐" : value.name());
            name.setFont(name.getFont().deriveFont(selected ? Font.BOLD : Font.PLAIN, 13f));
            count.setText(Integer.toString(value.trackCount()));
            name.setForeground(selected ? DarkTheme.TEXT : new Color(0xD2, 0xD7, 0xE2));
            count.setForeground(selected ? DarkTheme.PRIMARY_HOVER : DarkTheme.MUTED);
            setToolTipText(value.name() + "（" + value.trackCount() + " 首）");
            return this;
        }
    }

    private final class TrackIndexRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean selected, boolean focus, int row, int column) {
            putClientProperty("html.disable", Boolean.TRUE);
            super.getTableCellRendererComponent(table, value, selected, false, row, column);
            setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
            int modelRow = table.convertRowIndexToModel(row);
            var song = songs.song(modelRow);
            var pState = previewPlayer.songState(song.id());
            if (pState == AudioPreviewPlayer.State.PLAYING) {
                setText("");
                setIcon(UiIcons.equalizer(14, previewAnimPhase, DarkTheme.PRIMARY_HOVER));
                setToolTipText("正在试听：" + song.title());
            } else if (pState == AudioPreviewPlayer.State.LOADING) {
                setText("");
                setIcon(UiIcons.spinner(14, previewAnimPhase, DarkTheme.PRIMARY_HOVER));
                setToolTipText("正在缓冲试听：" + song.title());
            } else {
                setIcon(null);
                setForeground(selected ? DarkTheme.TEXT : DarkTheme.MUTED);
                setToolTipText("双击试听歌曲");
            }
            return this;
        }
    }

    private final class SongRenderer extends JPanel implements TableCellRenderer {
        private final JLabel name = new JLabel();
        private final JLabel artist = new JLabel();

        SongRenderer() {
            super(new GridLayout(2, 1, 0, 2));
            setBorder(BorderFactory.createEmptyBorder(7, 12, 7, 12));
            name.putClientProperty("html.disable", Boolean.TRUE);
            artist.putClientProperty("html.disable", Boolean.TRUE);
            name.setFont(name.getFont().deriveFont(Font.BOLD, 13.5f));
            artist.setFont(artist.getFont().deriveFont(12f));
            add(name);
            add(artist);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean selected, boolean focus, int row, int column) {
            var song = (Song) value;
            boolean playing = previewPlayer.isPlaying(song.id());
            name.setText(song.title() + (song.detailAvailable() ? "" : "（详情暂不可用）"));
            artist.setText(song.artistText());
            name.setForeground(playing ? DarkTheme.PRIMARY_HOVER : DarkTheme.TEXT);
            artist.setForeground(playing ? new Color(0x9D, 0xA6, 0xE8) : DarkTheme.MUTED);
            setBackground(selected ? table.getSelectionBackground() : table.getBackground());
            setToolTipText(song.title() + " — " + song.artistText() + "（双击试听）");
            return this;
        }
    }

    private final class PreviewPillPanel extends JPanel {
        private final JLabel iconLabel = new JLabel();
        private final JLabel titleLabel = new JLabel();
        private final UiStyle.PillLabel trialBadge = new UiStyle.PillLabel(
                "片段", new Color(0xA8, 0xB2, 0xF5), new Color(0x27, 0x2E, 0x4A));
        private final JLabel timeLabel = new JLabel();
        private final JButton stopButton = UiStyle.ghostButton("", UiIcons.stopSmall());
        private AudioPreviewPlayer.State state = AudioPreviewPlayer.State.IDLE;
        private long positionMillis;
        private long durationMillis;
        private double phase;
        private int targetHeight = 32;

        PreviewPillPanel() {
            super(new GridBagLayout());
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(0, 10, 2, 4));

            titleLabel.putClientProperty("html.disable", Boolean.TRUE);
            titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 12.5f));

            trialBadge.setFont(trialBadge.getFont().deriveFont(Font.BOLD, 10.5f));
            trialBadge.setBorder(BorderFactory.createEmptyBorder(1, 5, 1, 5));
            trialBadge.setVisible(false);

            timeLabel.putClientProperty("html.disable", Boolean.TRUE);
            timeLabel.setFont(timeLabel.getFont().deriveFont(Font.PLAIN, 11.5f));
            timeLabel.setForeground(DarkTheme.MUTED);

            stopButton.setPreferredSize(new Dimension(24, 24));
            stopButton.setMargin(new Insets(2, 2, 2, 2));
            stopButton.setToolTipText("停止试听");
            stopButton.putClientProperty(FlatClientProperties.STYLE,
                    "arc: 6; background: #00000000; foreground: #9AA2B2; hoverBackground: #2E3546; pressedBackground: #3A4358");
            stopButton.addActionListener(event -> previewPlayer.stop());

            var gbc = new GridBagConstraints();
            gbc.gridy = 0;
            gbc.anchor = GridBagConstraints.CENTER;

            gbc.gridx = 0;
            gbc.insets = new Insets(0, 0, 0, 7);
            add(iconLabel, gbc);

            gbc.gridx = 1;
            gbc.insets = new Insets(0, 0, 0, 6);
            add(titleLabel, gbc);

            gbc.gridx = 2;
            gbc.insets = new Insets(0, 0, 0, 6);
            add(trialBadge, gbc);

            gbc.gridx = 3;
            gbc.insets = new Insets(0, 0, 0, 3);
            add(timeLabel, gbc);

            gbc.gridx = 4;
            gbc.insets = new Insets(0, 0, 0, 0);
            add(stopButton, gbc);
        }

        void setTargetHeight(int height) {
            this.targetHeight = height;
        }

        @Override
        public Dimension getPreferredSize() {
            var base = super.getPreferredSize();
            return new Dimension(base.width, Math.max(base.height, targetHeight));
        }

        void updateSnapshot(AudioPreviewPlayer.Snapshot snap, double animPhase) {
            this.state = snap.state();
            this.positionMillis = snap.positionMillis();
            this.durationMillis = snap.durationMillis();
            this.phase = animPhase;

            var song = snap.song();
            String songTitle = song != null ? elideText(song.title(), 16) : "";
            titleLabel.setText(songTitle);
            setToolTipText(song == null ? null : song.title() + " — " + song.artistText());

            if (state == AudioPreviewPlayer.State.LOADING) {
                titleLabel.setForeground(new Color(0xC6, 0xCD, 0xDC));
                trialBadge.setVisible(false);
                timeLabel.setText("缓冲中…");
                iconLabel.setIcon(UiIcons.spinner(14, phase, DarkTheme.PRIMARY_HOVER));
            } else {
                titleLabel.setForeground(DarkTheme.TEXT);
                trialBadge.setVisible(snap.trial());
                String pos = formatClock(snap.positionSeconds());
                int durSec = snap.durationSeconds();
                timeLabel.setText(durSec > 0 ? pos + " / " + formatClock(durSec) : pos);
                iconLabel.setIcon(UiIcons.equalizer(14, phase, DarkTheme.PRIMARY_HOVER));
            }
        }

        void updateAnimation(double animPhase) {
            this.phase = animPhase;
            if (state == AudioPreviewPlayer.State.LOADING) {
                iconLabel.setIcon(UiIcons.spinner(14, phase, DarkTheme.PRIMARY_HOVER));
            } else if (state == AudioPreviewPlayer.State.PLAYING) {
                iconLabel.setIcon(UiIcons.equalizer(14, phase, DarkTheme.PRIMARY_HOVER));
            }
            repaint();
        }

        private static String formatClock(int totalSeconds) {
            return "%d:%02d".formatted(totalSeconds / 60, totalSeconds % 60);
        }

        @Override
        protected void paintComponent(Graphics raw) {
            var g = (Graphics2D) raw.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                float w = getWidth();
                float h = getHeight();
                var shape = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, 8f, 8f);
                g.setColor(new Color(0x1D, 0x21, 0x2C));
                g.fill(shape);

                var oldClip = g.getClip();
                g.clip(shape);
                float barH = 2.2f;
                float barY = h - barH;
                g.setColor(new Color(0x28, 0x2E, 0x3D));
                g.fill(new RoundRectangle2D.Float(0f, barY, w, barH, 0f, 0f));

                if (state == AudioPreviewPlayer.State.PLAYING && durationMillis > 0) {
                    float ratio = Math.max(0f, Math.min(1f, (float) positionMillis / (float) durationMillis));
                    float fillW = Math.max(3f, w * ratio);
                    g.setColor(DarkTheme.PRIMARY_HOVER);
                    g.fill(new RoundRectangle2D.Float(0f, barY, fillW, barH, 0f, 0f));
                } else if (state == AudioPreviewPlayer.State.LOADING) {
                    float segW = w * 0.28f;
                    float travel = (float) ((phase * 0.16) % 1.0);
                    if (travel < 0) travel += 1f;
                    float sx = -segW + (w + segW) * travel;
                    g.setColor(new Color(0x6E, 0x7A, 0xE2, 195));
                    g.fill(new RoundRectangle2D.Float(sx, barY, segW, barH, 2f, 2f));
                }
                g.setClip(oldClip);

                g.setColor(new Color(0x34, 0x3D, 0x52));
                g.setStroke(new BasicStroke(1f));
                g.draw(shape);
            } finally {
                g.dispose();
            }
            super.paintComponent(raw);
        }
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        previewAnimTimer.stop();
        previewPlayer.close();
        resultTimer.stop();
        batchResults.clear();
        if (suggestions != null) suggestions.close();
        for (var dialog : List.copyOf(dialogs)) dialog.dispose();
        subscriptions.session(null);
        controller.close();
        if (background != null) background.close();
        downloads.close();
        queue.close();
    }
}
