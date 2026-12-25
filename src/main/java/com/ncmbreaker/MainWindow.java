package com.ncmbreaker;

import com.ncmbreaker.app.AppSettingsStore;
import com.ncmbreaker.app.AppSettingsStore.Directory;
import com.ncmbreaker.app.AppVersion;
import com.ncmbreaker.app.FileSize;
import com.ncmbreaker.app.NeteaseDirectoryDetector;
import com.ncmbreaker.app.UpdateChecker;
import com.ncmbreaker.app.UpdateChecker.ReleaseInfo;
import com.ncmbreaker.audio.AudioProcessingService;
import com.ncmbreaker.audio.AudioResult;
import com.ncmbreaker.audio.OutputPlanner;
import com.ncmbreaker.audio.ProcessingOptions;
import com.ncmbreaker.audio.TrackMetadata;
import com.ncmbreaker.download.DownloadCancellation;
import com.ncmbreaker.netease.auth.LoginSession;
import com.ncmbreaker.netease.music.MusicException;
import com.ncmbreaker.ui.ConversionOptionsDialog;
import com.ncmbreaker.ui.ProcessingOptionsPanel;
import com.ncmbreaker.ui.UiIcons;
import com.ncmbreaker.ui.UiStyle;
import com.ncmbreaker.ui.WorkspaceTabs;
import com.ncmbreaker.ui.account.AccountMenu;
import com.ncmbreaker.ui.music.MusicPanel;
import com.ncmbreaker.ui.support.AboutDialog;
import com.ncmbreaker.ui.support.StarInvitation;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReferenceArray;

public final class MainWindow extends JFrame {
    private final AppSettingsStore settings = new AppSettingsStore();
    private final NcmFileIO fileIO = new NcmFileIO();
    private final FileTableModel tableModel = new FileTableModel();
    private final TableRowSorter<FileTableModel> fileSorter = new TableRowSorter<>(tableModel);
    private final Set<Path> knownPaths = new HashSet<>();

    private final JButton addFilesButton = UiStyle.button("添加文件", UiIcons.filePlus());
    private final JButton addFolderButton = UiStyle.button("添加文件夹", UiIcons.folderPlus());
    private final JButton detectNeteaseButton = UiStyle.button("网易云目录", UiIcons.musicFolder());
    private final JButton emptyAddFilesButton = UiStyle.primaryButton("添加 NCM 文件", UiIcons.filePlus());
    private final JButton emptyAddFolderButton = UiStyle.button("添加文件夹", UiIcons.folderPlus());
    private final JButton emptyDetectNeteaseButton = UiStyle.button("扫描网易云目录", UiIcons.musicFolder());
    private final JButton emptyOptionsButton = UiStyle.ghostButton("转换设置", UiIcons.settings());
    private final JButton selectionButton = UiStyle.button("批量选择", UiIcons.chevronDown());
    private final JTextField conversionFilter = UiStyle.searchField("筛选文件、格式或状态…");
    private final JButton exportCoverButton = UiStyle.ghostButton("导出封面", UiIcons.image());
    private final JButton removeButton = UiStyle.ghostButton("移除所选", UiIcons.trash());
    private final JButton clearButton = UiStyle.ghostButton("清空列表", null);
    private final JButton browseOutputButton = UiStyle.button("更改目录", UiIcons.folder());
    private final JButton openOutputButton = UiStyle.ghostButton("打开目录", UiIcons.externalLink());
    private final JButton optionsButton = UiStyle.button("转换设置", UiIcons.settings());
    private final JButton cancelButton = UiStyle.button("取消");
    private final JButton startButton = UiStyle.primaryButton("开始转换");
    private final JButton aboutButton = UiStyle.iconButton(UiIcons.info(false), "关于 NCM Breaker（v" + AppVersion.current() + "）");

    private Path outputDirectory;
    private final JLabel outputPathLabel = new JLabel();
    private final JLabel summaryLabel = new JLabel("0 个文件");
    private final JProgressBar overallProgress = new JProgressBar(0, 100);
    private final JPanel centerCards = new JPanel(new CardLayout());
    private final JTable table;
    private final WorkspaceTabs pages = new WorkspaceTabs();
    private final AccountMenu accountMenu = new AccountMenu();
    private final MusicPanel musicPanel = new MusicPanel(settings);
    private final StarInvitation starInvitation;
    private final Timer startupUpdateTimer;

    private SwingWorker<?, ?> scanWorker;
    private SwingWorker<?, ?> detectWorker;
    private SwingWorker<ReleaseInfo, Void> updateCheckWorker;
    private ReleaseInfo latestRelease;
    private ConversionWorker conversionWorker;
    private boolean closing;
    private LoginSession currentSession;

    public MainWindow() {
        super("NCM Breaker");
        outputDirectory = settings.directory(Directory.CONVERSION_OUTPUT, Path.of(defaultOutputPath()))
                .toAbsolutePath().normalize();
        starInvitation = new StarInvitation(this, () -> closing || busy() || musicPanel.isBusy());
        startupUpdateTimer = new Timer(2500, event -> checkUpdatesQuietly());
        startupUpdateTimer.setRepeats(false);
        table = createTable();
        selectionButton.setHorizontalTextPosition(SwingConstants.LEFT);
        detectNeteaseButton.setToolTipText("自动探测并扫描网易云音乐本地下载目录");
        emptyDetectNeteaseButton.setToolTipText("自动探测并扫描网易云音乐本地下载目录");
        openOutputButton.setToolTipText("在文件管理器中打开输出目录");
        aboutButton.setName("header.about");

        musicPanel.setLoginAction(this::showAccountPage);
        musicPanel.setTaskSuccessListener(starInvitation::taskSucceeded);
        accountMenu.setSessionListener(session -> {
            currentSession = session;
            musicPanel.setSession(session);
        });

        configureWindow();
        musicPanel.bindBackground(this, this::closeWindow, this::busy);
        buildLayout();
        bindActions();
        refreshOutputSummary();
        updateControls();
        settings.setErrorHandler(message -> SwingUtilities.invokeLater(() -> {
            if (!closing && isDisplayable()) {
                JOptionPane.showMessageDialog(this, message, "设置", JOptionPane.WARNING_MESSAGE);
            }
        }));
        accountMenu.restoreLogin();
        startupUpdateTimer.start();
    }

    private void configureWindow() {
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                if (!musicPanel.hideOnClose()) closeWindow();
            }

            @Override
            public void windowClosed(WindowEvent event) {
                stopAutomaticCheck();
                if (detectWorker != null) detectWorker.cancel(true);
                settings.close();
                starInvitation.close();
                musicPanel.close();
                accountMenu.close();
            }
        });
        setMinimumSize(new Dimension(960, 640));
        setSize(1120, 760);
        setLocationRelativeTo(null);
        setIconImages(List.of(
                UiIcons.createAppIcon(16),
                UiIcons.createAppIcon(32),
                UiIcons.createAppIcon(48),
                UiIcons.createAppIcon(64)
        ));
        getContentPane().setBackground(DarkTheme.WINDOW);
    }

    private void buildLayout() {
        var conversionPage = createConversionPage();
        pages.addTab("本地转换", conversionPage);
        pages.addTab("音乐下载", musicPanel);
        pages.addTab("下载任务", musicPanel.downloadView());
        musicPanel.setTaskCountListener(pages::setTaskCount);
        musicPanel.setShowDownloadsAction(() -> pages.setSelectedIndex(2));
        musicPanel.setShowMusicAction(() -> pages.setSelectedIndex(1));

        var root = new JPanel(new BorderLayout());
        root.setBackground(DarkTheme.WINDOW);
        root.add(createHeader(), BorderLayout.NORTH);
        root.add(pages, BorderLayout.CENTER);
        setContentPane(root);
    }

    public void showAccountPage() {
        accountMenu.showAccount();
    }

    private JPanel createHeader() {
        var header = new JPanel(new GridBagLayout());
        header.setBackground(DarkTheme.CHROME);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DarkTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(8, 20, 8, 20)
        ));

        var brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        brand.setOpaque(false);
        var mark = new JLabel(new ImageIcon(UiIcons.createAppIcon(28)), SwingConstants.CENTER);
        brand.add(mark);
        var title = new JLabel("NCM Breaker");
        title.setForeground(DarkTheme.TEXT);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 15f));
        title.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 4));
        brand.add(title);

        var gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 1.0;
        gbc.anchor = GridBagConstraints.WEST;
        header.add(brand, gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.0;
        gbc.anchor = GridBagConstraints.CENTER;
        header.add(pages.navBar(), gbc);

        var rightWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightWrap.setOpaque(false);
        rightWrap.add(aboutButton);
        rightWrap.add(accountMenu);
        gbc.gridx = 2;
        gbc.weightx = 1.0;
        gbc.anchor = GridBagConstraints.EAST;
        header.add(rightWrap, gbc);

        return header;
    }

    private JPanel createConversionPage() {
        var page = new JPanel(new BorderLayout(0, 12));
        page.setBackground(DarkTheme.WINDOW);
        page.setBorder(BorderFactory.createEmptyBorder(16, 20, 0, 20));

        var workspaceCard = UiStyle.card(new BorderLayout());
        workspaceCard.add(createToolbar(), BorderLayout.NORTH);

        var dropzone = createDropzone();
        var scroll = UiStyle.scrollPane(table);
        scroll.getViewport().setBackground(DarkTheme.SURFACE);

        var importer = new NcmTransferHandler();
        page.setTransferHandler(importer);
        workspaceCard.setTransferHandler(importer);
        dropzone.setTransferHandler(importer);
        table.setTransferHandler(importer);
        scroll.setTransferHandler(importer);
        scroll.getViewport().setTransferHandler(importer);

        centerCards.setOpaque(false);
        centerCards.add(dropzone, "empty");
        centerCards.add(scroll, "table");
        workspaceCard.add(centerCards, BorderLayout.CENTER);

        var outer = new JPanel(new BorderLayout());
        outer.setBackground(DarkTheme.WINDOW);
        outer.add(page, BorderLayout.CENTER);
        page.add(workspaceCard, BorderLayout.CENTER);
        outer.add(createFooter(), BorderLayout.SOUTH);
        return outer;
    }

    private JPanel createToolbar() {
        var toolbar = new JPanel(new BorderLayout());
        toolbar.setOpaque(false);
        toolbar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DarkTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(10, 14, 10, 14)
        ));

        var left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        left.add(addFilesButton);
        left.add(addFolderButton);
        left.add(detectNeteaseButton);

        var selections = new JPopupMenu();
        for (var label : new String[]{"选择全部可转换文件", "只选择失败文件", "只选择未完成文件", "取消已完成文件的选择", "取消全部选择"}) {
            var item = new JMenuItem(label);
            item.addActionListener(event -> {
                if (busy()) return;
                for (var entry : tableModel.entries()) {
                    if (!entry.canConvert()) continue;
                    entry.selected = switch (label) {
                        case "选择全部可转换文件" -> true;
                        case "只选择失败文件" -> entry.state == RowState.FAILED;
                        case "只选择未完成文件" -> entry.state != RowState.DONE && entry.state != RowState.SKIPPED;
                        case "取消已完成文件的选择" -> entry.selected && entry.state != RowState.DONE && entry.state != RowState.SKIPPED;
                        default -> false;
                    };
                }
                tableModel.refresh();
                table.getTableHeader().repaint();
                updateControls();
            });
            selections.add(item);
        }
        selectionButton.addActionListener(event -> selections.show(selectionButton, 0, selectionButton.getHeight() + 4));
        left.add(selectionButton);
        toolbar.add(left, BorderLayout.WEST);

        var right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        conversionFilter.setName("conversion.filter");
        conversionFilter.setPreferredSize(new Dimension(210, 34));
        right.add(conversionFilter);
        right.add(exportCoverButton);
        right.add(removeButton);
        right.add(clearButton);
        toolbar.add(right, BorderLayout.EAST);
        return toolbar;
    }

    private JPanel createDropzone() {
        var outer = new JPanel(new GridBagLayout());
        outer.setBackground(DarkTheme.SURFACE);
        outer.setBorder(BorderFactory.createEmptyBorder(28, 28, 28, 28));

        var box = new JPanel() {
            @Override protected void paintComponent(Graphics raw) {
                super.paintComponent(raw);
                var g = (Graphics2D) raw.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(DarkTheme.SURFACE_SOFT);
                    g.fill(new RoundRectangle2D.Float(2, 2, getWidth() - 4, getHeight() - 4, 16, 16));
                    g.setColor(DarkTheme.BORDER);
                    g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                            10f, new float[]{6f, 6f}, 0f));
                    g.draw(new RoundRectangle2D.Float(2, 2, getWidth() - 4, getHeight() - 4, 16, 16));
                } finally {
                    g.dispose();
                }
            }
        };
        box.setOpaque(false);
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setBorder(BorderFactory.createEmptyBorder(40, 56, 40, 56));

        var iconLabel = new JLabel(UiIcons.dropzoneAudio(52));
        iconLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        box.add(iconLabel);
        box.add(Box.createVerticalStrut(16));

        var headline = new JLabel("拖入 .ncm 文件或文件夹到这里");
        headline.setFont(headline.getFont().deriveFont(Font.BOLD, 16f));
        headline.setForeground(DarkTheme.TEXT);
        headline.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 4));
        headline.setAlignmentX(Component.CENTER_ALIGNMENT);
        box.add(headline);
        box.add(Box.createVerticalStrut(6));

        var hint = new JLabel("支持自动递归扫描子目录，识别 MP3 / FLAC 容器并写入音乐标签与封面");
        hint.setForeground(DarkTheme.MUTED);
        hint.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 4));
        hint.setAlignmentX(Component.CENTER_ALIGNMENT);
        box.add(hint);
        box.add(Box.createVerticalStrut(20));

        var buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(Component.CENTER_ALIGNMENT);
        buttons.add(emptyAddFilesButton);
        buttons.add(emptyAddFolderButton);
        buttons.add(emptyDetectNeteaseButton);
        box.add(buttons);
        box.add(Box.createVerticalStrut(10));

        emptyOptionsButton.setMargin(new Insets(5, 16, 5, 16));
        var settingsRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        settingsRow.setOpaque(false);
        settingsRow.setAlignmentX(Component.CENTER_ALIGNMENT);
        settingsRow.add(emptyOptionsButton);
        box.add(settingsRow);

        outer.add(box);
        return outer;
    }

    private JPanel createFooter() {
        var footer = new JPanel(new GridBagLayout());
        footer.setBackground(DarkTheme.CHROME);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, DarkTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(10, 20, 10, 20)
        ));

        var left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        var saveCaption = new JLabel("保存到");
        saveCaption.setForeground(DarkTheme.MUTED);
        left.add(saveCaption);

        outputPathLabel.setForeground(DarkTheme.TEXT);
        outputPathLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 4));
        outputPathLabel.putClientProperty("html.disable", Boolean.TRUE);
        left.add(outputPathLabel);
        left.add(browseOutputButton);
        left.add(openOutputButton);

        var gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 1.0;
        gbc.anchor = GridBagConstraints.WEST;
        footer.add(left, gbc);

        optionsButton.setMargin(new Insets(6, 18, 6, 18));
        optionsButton.setVisible(false);
        var center = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        center.setOpaque(false);
        center.add(optionsButton);
        gbc.gridx = 1;
        gbc.weightx = 0.0;
        gbc.anchor = GridBagConstraints.CENTER;
        footer.add(center, gbc);

        var right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        right.setOpaque(false);
        summaryLabel.setForeground(DarkTheme.MUTED);
        summaryLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 4));
        right.add(summaryLabel);

        overallProgress.setPreferredSize(new Dimension(140, 8));
        overallProgress.setStringPainted(false);
        overallProgress.setVisible(false);
        right.add(overallProgress);

        cancelButton.setVisible(false);
        startButton.setPreferredSize(new Dimension(112, 34));
        right.add(cancelButton);
        right.add(startButton);
        gbc.gridx = 2;
        gbc.weightx = 1.0;
        gbc.anchor = GridBagConstraints.EAST;
        footer.add(right, gbc);
        return footer;
    }

    private JTable createTable() {
        var result = new JTable(tableModel) {
            @Override
            public String getToolTipText(MouseEvent event) {
                var row = rowAtPoint(event.getPoint());
                if (row < 0) {
                    return null;
                }
                var entry = tableModel.entryAt(convertRowIndexToModel(row));
                return entry.message == null || entry.message.isBlank()
                        ? entry.source.toString()
                        : entry.source + "：" + entry.message;
            }
        };
        UiStyle.table(result, 46);
        result.setRowSorter(fileSorter);
        fileSorter.setSortable(0, false);
        fileSorter.setComparator(1, Comparator.comparing(
                (FileEntry entry) -> entry.source.getFileName().toString(), String.CASE_INSENSITIVE_ORDER));
        for (int col : new int[]{2, 3, 4}) {
            fileSorter.setComparator(col, String.CASE_INSENSITIVE_ORDER);
        }

        result.setDefaultRenderer(FileEntry.class, new FileRenderer());
        result.setDefaultRenderer(RowState.class, new StatusRenderer());
        result.getColumnModel().getColumn(5).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable tbl, Object value, boolean sel, boolean foc, int r, int c) {
                putClientProperty("html.disable", Boolean.TRUE);
                super.getTableCellRendererComponent(tbl, value instanceof Long bytes ? formatBytes(bytes) : "", sel, false, r, c);
                setForeground(sel ? tbl.getSelectionForeground() : DarkTheme.TEXT);
                setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
                return this;
            }
        });

        var badgeRenderer = new FormatBadgeRenderer();
        result.getColumnModel().getColumn(3).setCellRenderer(badgeRenderer);
        result.getColumnModel().getColumn(4).setCellRenderer(badgeRenderer);

        result.getColumnModel().getColumn(0).setMinWidth(44);
        result.getColumnModel().getColumn(0).setMaxWidth(44);
        result.getColumnModel().getColumn(1).setPreferredWidth(390);
        result.getColumnModel().getColumn(2).setPreferredWidth(125);
        result.getColumnModel().getColumn(3).setPreferredWidth(72);
        result.getColumnModel().getColumn(4).setPreferredWidth(72);
        result.getColumnModel().getColumn(5).setPreferredWidth(88);
        result.getColumnModel().getColumn(6).setPreferredWidth(155);

        UiStyle.installHeaderCheckBox(
                result,
                0,
                this::allVisibleSelectableChecked,
                () -> !busy() && hasVisibleConvertible(),
                this::toggleVisibleSelectable
        );
        conversionFilter.getDocument().addDocumentListener(new DocumentListener() {
            private void applyFilter() {
                var query = conversionFilter.getText().strip().toLowerCase(Locale.ROOT);
                fileSorter.setRowFilter(query.isEmpty() ? null : new RowFilter<>() {
                    @Override
                    public boolean include(Entry<? extends FileTableModel, ? extends Integer> item) {
                        var entry = tableModel.entryAt(item.getIdentifier());
                        var meta = entry.inspection.metadata();
                        var haystack = (entry.source.getFileName() + " "
                                + entry.inspection.profile() + " "
                                + entry.inspection.audioFormat() + " "
                                + entry.inspection.coverFormat() + " "
                                + entry.state.text + " "
                                + (entry.message == null ? "" : entry.message) + " "
                                + (meta == null ? "" : meta.title() + " " + meta.artistDisplay() + " " + meta.album()))
                                .toLowerCase(Locale.ROOT);
                        return haystack.contains(query);
                    }
                });
                result.getTableHeader().repaint();
                updateSummary();
            }
            @Override public void insertUpdate(DocumentEvent event) { applyFilter(); }
            @Override public void removeUpdate(DocumentEvent event) { applyFilter(); }
            @Override public void changedUpdate(DocumentEvent event) { applyFilter(); }
        });
        installTableContextMenu(result);
        return result;
    }

    private List<FileEntry> visibleSelectableEntries() {
        if (table == null) return List.of();
        var list = new ArrayList<FileEntry>(table.getRowCount());
        for (int viewRow = 0; viewRow < table.getRowCount(); viewRow++) {
            var entry = tableModel.entryAt(table.convertRowIndexToModel(viewRow));
            if (entry.canConvert()) list.add(entry);
        }
        return list;
    }

    private boolean hasVisibleConvertible() {
        return !visibleSelectableEntries().isEmpty();
    }

    private boolean allVisibleSelectableChecked() {
        var visible = visibleSelectableEntries();
        return !visible.isEmpty() && visible.stream().allMatch(entry -> entry.selected);
    }

    private void toggleVisibleSelectable() {
        var visible = visibleSelectableEntries();
        boolean select = visible.stream().anyMatch(entry -> !entry.selected);
        visible.forEach(entry -> entry.selected = select);
        tableModel.refresh();
        updateControls();
    }

    private void installTableContextMenu(JTable targetTable) {
        targetTable.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) { maybeShowPopup(event); }
            @Override public void mouseReleased(MouseEvent event) { maybeShowPopup(event); }

            private void maybeShowPopup(MouseEvent event) {
                if (!event.isPopupTrigger()) return;
                int row = targetTable.rowAtPoint(event.getPoint());
                if (row >= 0 && !targetTable.isRowSelected(row)) {
                    targetTable.setRowSelectionInterval(row, row);
                }
                FileEntry entry = row >= 0
                        ? tableModel.entryAt(targetTable.convertRowIndexToModel(row))
                        : null;
                var menu = new JPopupMenu();

                var revealOut = new JMenuItem("定位输出文件");
                revealOut.setEnabled(entry != null && entry.output != null && Files.exists(entry.output));
                revealOut.addActionListener(e -> {
                    if (entry != null && entry.output != null) revealPath(entry.output);
                });
                menu.add(revealOut);

                var revealSrc = new JMenuItem("定位源 NCM 文件");
                revealSrc.setEnabled(entry != null && !entry.sourceRemoved && Files.exists(entry.source));
                revealSrc.addActionListener(e -> {
                    if (entry != null) revealPath(entry.source);
                });
                menu.add(revealSrc);

                var openOutDir = new JMenuItem("打开输出目录");
                openOutDir.addActionListener(e -> openOutputDirectory());
                menu.add(openOutDir);

                if (entry != null) {
                    menu.addSeparator();
                    var removeRow = new JMenuItem("从列表移除");
                    removeRow.setEnabled(!busy());
                    removeRow.addActionListener(e -> {
                        if (busy()) return;
                        tableModel.removeEntry(entry);
                        knownPaths.remove(entry.source);
                        targetTable.getTableHeader().repaint();
                        updateControls();
                    });
                    menu.add(removeRow);
                }

                menu.show(event.getComponent(), event.getX(), event.getY());
            }
        });
    }

    private void bindActions() {
        addFilesButton.addActionListener(event -> chooseFiles());
        addFolderButton.addActionListener(event -> chooseFolder());
        detectNeteaseButton.addActionListener(event -> detectNeteaseDirectories());
        emptyAddFilesButton.addActionListener(event -> chooseFiles());
        emptyAddFolderButton.addActionListener(event -> chooseFolder());
        emptyDetectNeteaseButton.addActionListener(event -> detectNeteaseDirectories());
        emptyOptionsButton.addActionListener(event -> openConversionOptions());
        browseOutputButton.addActionListener(event -> chooseOutputDirectory());
        openOutputButton.addActionListener(event -> openOutputDirectory());
        optionsButton.addActionListener(event -> openConversionOptions());
        removeButton.addActionListener(event -> removeSelected());
        clearButton.addActionListener(event -> clearEntries());
        startButton.addActionListener(event -> startConversion());
        exportCoverButton.addActionListener(event -> exportCovers());
        cancelButton.addActionListener(event -> cancelConversion());
        aboutButton.addActionListener(event -> showAboutDialog());
    }

    private void showAboutDialog() {
        var dialog = new AboutDialog(this, settings, latestRelease, this::stopAutomaticCheck, this::applyReleaseInfo);
        dialog.setVisible(true);
    }

    private void stopAutomaticCheck() {
        startupUpdateTimer.stop();
        if (updateCheckWorker != null) updateCheckWorker.cancel(true);
    }

    private void checkUpdatesQuietly() {
        if (closing || updateCheckWorker != null || !settings.beginAutomaticUpdateCheck()) return;
        updateCheckWorker = new SwingWorker<>() {
            @Override protected ReleaseInfo doInBackground() throws Exception {
                return UpdateChecker.checkAutomatically();
            }
            @Override protected void done() {
                updateCheckWorker = null;
                if (closing || isCancelled()) return;
                try {
                    applyReleaseInfo(get());
                } catch (Exception ignored) {
                }
            }
        };
        updateCheckWorker.execute();
    }

    private void applyReleaseInfo(ReleaseInfo info) {
        if (info == null) return;
        latestRelease = info;
        aboutButton.setIcon(UiIcons.info(info.updateAvailable()));
        aboutButton.setToolTipText(info.updateAvailable()
                ? "发现新版本 " + info.tagName() + "，点击查看详情"
                : "关于 NCM Breaker（v" + AppVersion.current() + "）");
    }

    private void openOutputDirectory() {
        var target = outputDirectory;
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                Files.createDirectories(target);
                Desktop.getDesktop().open(target.toFile());
                return null;
            }
            @Override protected void done() {
                try {
                    get();
                } catch (Exception exception) {
                    if (!closing) {
                        JOptionPane.showMessageDialog(MainWindow.this,
                                "无法打开输出目录：\n" + target, "打开目录", JOptionPane.WARNING_MESSAGE);
                    }
                }
            }
        }.execute();
    }

    private void revealPath(Path path) {
        var normalized = path.toAbsolutePath().normalize();
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE_FILE_DIR)
                        && Files.exists(normalized)) {
                    Desktop.getDesktop().browseFileDirectory(normalized.toFile());
                    return null;
                }
                if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")
                        && Files.exists(normalized)) {
                    new ProcessBuilder("explorer.exe", "/select," + normalized).start();
                    return null;
                }
                var dir = Files.isDirectory(normalized) ? normalized : normalized.getParent();
                if (dir != null && Files.isDirectory(dir)) {
                    Desktop.getDesktop().open(dir.toFile());
                }
                return null;
            }
            @Override protected void done() {
                try {
                    get();
                } catch (Exception ignored) {
                    if (!closing) {
                        JOptionPane.showMessageDialog(MainWindow.this,
                                "文件路径：\n" + normalized, "定位文件", JOptionPane.INFORMATION_MESSAGE);
                    }
                }
            }
        }.execute();
    }

    private void detectNeteaseDirectories() {
        if (closing || busy()) return;
        detectWorker = new SwingWorker<List<Path>, Void>() {
            @Override protected List<Path> doInBackground() {
                return NeteaseDirectoryDetector.detect();
            }
            @Override protected void done() {
                detectWorker = null;
                updateControls();
                if (closing || isCancelled()) return;
                try {
                    var found = get();
                    if (found.isEmpty()) {
                        int choice = JOptionPane.showConfirmDialog(MainWindow.this,
                                "未检测到网易云音乐默认下载目录，是否手动选择文件夹？",
                                "扫描网易云目录", JOptionPane.YES_NO_OPTION, JOptionPane.INFORMATION_MESSAGE);
                        if (choice == JOptionPane.YES_OPTION) chooseFolder();
                        return;
                    }
                    settings.setDirectory(Directory.NCM_INPUT, found.get(0));
                    scan(found);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException exception) {
                    JOptionPane.showMessageDialog(MainWindow.this,
                            "检测网易云下载目录失败", "扫描网易云目录", JOptionPane.WARNING_MESSAGE);
                }
            }
        };
        detectWorker.execute();
        updateControls();
    }

    private void refreshOutputSummary() {
        outputPathLabel.setText(elide(outputDirectory.toString(), 28));
        outputPathLabel.setToolTipText(outputDirectory.toString());
        var tip = "配置输出目录结构、原文件清理、音乐标签、专辑封面与歌词选项";
        optionsButton.setToolTipText(tip);
        emptyOptionsButton.setToolTipText(tip);
    }

    private void openConversionOptions() {
        if (busy()) return;
        var selected = tableModel.convertibleSelected();
        var sourceEntries = selected.isEmpty()
                ? tableModel.entries().stream().filter(FileEntry::canConvert).toList()
                : selected;
        var previews = new ArrayList<ProcessingOptionsPanel.PreviewItem>();
        for (int index = 0; index < sourceEntries.size(); index++) {
            var entry = sourceEntries.get(index);
            previews.add(new ProcessingOptionsPanel.PreviewItem(
                    TrackMetadata.fromNcm(entry.inspection.metadata()),
                    entry.source, entry.inputRoot, entry.inspection.audioFormat(), index + 1));
        }
        long totalBytes = sourceEntries.stream().mapToLong(entry -> entry.inspection.audioSize()).sum();
        var dialog = new ConversionOptionsDialog(
                this, settings.processing(true), outputDirectory, previews, currentSession, totalBytes);
        dialog.setVisible(true);
        var selection = dialog.selection();
        if (selection == null || closing) return;
        outputDirectory = selection.directory();
        settings.setDirectory(Directory.CONVERSION_OUTPUT, outputDirectory);
        settings.setProcessing(true, selection.options());
        refreshOutputSummary();
        updateControls();
    }

    private void chooseFiles() {
        var chooser = ncmChooser();
        chooser.setMultiSelectionEnabled(true);
        chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            settings.setDirectory(Directory.NCM_INPUT, chooser.getCurrentDirectory().toPath());
            var roots = java.util.Arrays.stream(chooser.getSelectedFiles()).map(java.io.File::toPath).toList();
            scan(roots);
        }
    }

    private void chooseFolder() {
        var chooser = ncmChooser();
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            settings.setDirectory(Directory.NCM_INPUT, chooser.getSelectedFile().toPath());
            scan(List.of(chooser.getSelectedFile().toPath()));
        }
    }

    private void chooseOutputDirectory() {
        var chooser = new JFileChooser(AppSettingsStore.existingDirectory(outputDirectory));
        chooser.setDialogTitle("选择输出目录");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            outputDirectory = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
            settings.setDirectory(Directory.CONVERSION_OUTPUT, outputDirectory);
            refreshOutputSummary();
            updateControls();
        }
    }

    private JFileChooser ncmChooser() {
        var chooser = new JFileChooser(settings.chooserDirectory(Directory.NCM_INPUT, null));
        chooser.setDialogTitle("选择 NCM 文件");
        chooser.setFileFilter(new FileNameExtensionFilter("网易云 NCM 文件 (*.ncm)", "ncm"));
        return chooser;
    }

    private void scan(List<Path> roots) {
        if (closing || busy() || roots.isEmpty()) {
            return;
        }
        scanWorker = new SwingWorker<Void, FileEntry>() {
            private int found;
            @Override
            protected Void doInBackground() throws Exception {
                var files = fileIO.collectNcmFiles(roots);
                var inputRoots = roots.stream().map(path -> path.toAbsolutePath().normalize())
                        .map(path -> java.nio.file.Files.isDirectory(path) ? path : path.getParent())
                        .filter(java.util.Objects::nonNull).distinct()
                        .sorted(java.util.Comparator.comparingInt(Path::getNameCount).reversed()).toList();
                found = files.size();
                for (var path : files) {
                    if (isCancelled()) {
                        break;
                    }
                    var inspection = fileIO.inspect(path);
                    var inputRoot = inputRoots.stream().filter(path::startsWith).findFirst().orElse(path.getParent());
                    publish(new FileEntry(path, inspection, inputRoot));
                }
                return null;
            }

            @Override
            protected void process(List<FileEntry> entries) {
                for (var entry : entries) {
                    if (knownPaths.add(entry.source)) {
                        tableModel.add(entry);
                    }
                }
                updateControls();
            }

            @Override
            protected void done() {
                String errorMessage = null;
                try {
                    get();
                } catch (CancellationException ignored) {
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    errorMessage = "文件扫描被中断";
                } catch (ExecutionException exception) {
                    var cause = exception.getCause();
                    var detail = cause == null ? exception.getMessage() : cause.getMessage();
                    errorMessage = detail == null || detail.isBlank()
                            ? "读取文件或文件夹失败"
                            : "读取文件或文件夹失败：" + detail;
                }
                scanWorker = null;
                updateControls();
                if (errorMessage != null && !closing) {
                    JOptionPane.showMessageDialog(MainWindow.this, errorMessage, "扫描失败", JOptionPane.ERROR_MESSAGE);
                } else if (!closing && !isCancelled() && found == 0) {
                    JOptionPane.showMessageDialog(MainWindow.this, "没有找到 NCM 文件", "添加文件", JOptionPane.INFORMATION_MESSAGE);
                }
            }
        };
        scanWorker.execute();
        updateControls();
    }

    private final class NcmTransferHandler extends TransferHandler {
        @Override public boolean canImport(TransferSupport support) {
            if (closing || busy() || !support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return false;
            if (support.isDrop()) {
                if ((support.getSourceDropActions() & COPY) == 0) return false;
                support.setDropAction(COPY);
            }
            return true;
        }

        @Override public boolean importData(TransferSupport support) {
            if (!canImport(support)) return false;
            try {
                var value = support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                if (!(value instanceof List<?> files)) return false;
                var roots = files.stream().filter(java.io.File.class::isInstance)
                        .map(java.io.File.class::cast).map(java.io.File::toPath).toList();
                if (roots.isEmpty()) return false;
                scan(roots);
                return true;
            } catch (Exception exception) {
                JOptionPane.showMessageDialog(MainWindow.this, "无法读取拖入的文件，请重新拖入或使用添加文件", "添加文件", JOptionPane.ERROR_MESSAGE);
                return false;
            }
        }
    }

    private void removeSelected() {
        var removed = tableModel.removeSelected();
        removed.forEach(entry -> knownPaths.remove(entry.source));
        table.getTableHeader().repaint();
        updateControls();
    }

    private void clearEntries() {
        conversionFilter.setText("");
        fileSorter.setSortKeys(null);
        tableModel.clear();
        knownPaths.clear();
        table.getTableHeader().repaint();
        updateControls();
    }

    private void startConversion() {
        var selected = tableModel.convertibleSelected();
        if (selected.isEmpty() || busy()) {
            return;
        }
        var options = settings.processing(true);
        settings.setDirectory(Directory.CONVERSION_OUTPUT, outputDirectory);
        selected.forEach(entry -> entry.update(RowState.QUEUED, 0, "等待转换", null));
        tableModel.refresh();
        conversionWorker = new ConversionWorker(selected, outputDirectory, options);
        conversionWorker.execute();
        updateControls();
    }

    private void cancelConversion() {
        if (conversionWorker != null) {
            conversionWorker.requestCancellation();
            cancelButton.setEnabled(false);
        }
    }

    private void exportCovers() {
        var selected = tableModel.convertibleSelected();
        if (selected.isEmpty() || busy()) return;
        var chooser = new JFileChooser(AppSettingsStore.existingDirectory(outputDirectory));
        chooser.setDialogTitle("选择封面保存目录");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        var directory = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
        selected.forEach(entry -> entry.update(RowState.QUEUED, 0, "等待导出封面", null));
        conversionWorker = new ConversionWorker(selected, directory, settings.processing(true));
        conversionWorker.coversOnly = true;
        conversionWorker.execute();
        tableModel.refresh();
        updateControls();
    }

    private void closeWindow() {
        closing = true;
        stopAutomaticCheck();
        if (detectWorker != null) {
            detectWorker.cancel(true);
        }
        starInvitation.close();
        musicPanel.close();
        accountMenu.close();
        if (conversionWorker != null) {
            conversionWorker.requestCancellation();
            cancelButton.setEnabled(false);
            summaryLabel.setText("正在取消转换并清理临时文件");
            return;
        }
        if (scanWorker != null) {
            scanWorker.cancel(true);
        }
        dispose();
    }

    private void updateControls() {
        var busy = busy();
        var hasRows = tableModel.getRowCount() > 0;
        var selectedConvertible = tableModel.convertibleSelected();
        var hasSelected = !selectedConvertible.isEmpty();

        ((CardLayout) centerCards.getLayout()).show(centerCards, hasRows ? "table" : "empty");

        addFilesButton.setEnabled(!busy);
        addFolderButton.setEnabled(!busy);
        detectNeteaseButton.setEnabled(!busy);
        emptyAddFilesButton.setEnabled(!busy);
        emptyAddFolderButton.setEnabled(!busy);
        emptyDetectNeteaseButton.setEnabled(!busy);
        emptyOptionsButton.setEnabled(!busy);
        conversionFilter.setVisible(hasRows);
        conversionFilter.setEnabled(hasRows);
        removeButton.setEnabled(!busy && tableModel.hasSelected());
        clearButton.setEnabled(!busy && hasRows);
        selectionButton.setEnabled(!busy && hasRows);
        browseOutputButton.setEnabled(!busy);
        openOutputButton.setEnabled(true);
        optionsButton.setVisible(hasRows);
        optionsButton.setEnabled(!busy && hasRows);
        startButton.setEnabled(!busy && hasSelected);
        startButton.setText(hasSelected ? "开始转换 (" + selectedConvertible.size() + ")" : "开始转换");
        exportCoverButton.setEnabled(!busy && hasSelected);

        boolean converting = conversionWorker != null && !conversionWorker.isDone();
        cancelButton.setVisible(converting);
        cancelButton.setEnabled(converting);
        overallProgress.setVisible(converting);
        table.getTableHeader().repaint();
        updateSummary();
    }

    private boolean busy() {
        return scanWorker != null || detectWorker != null || conversionWorker != null;
    }

    private void updateSummary() {
        var entries = tableModel.entries();
        var success = entries.stream().filter(entry -> entry.state == RowState.DONE).count();
        var failed = entries.stream().filter(entry -> entry.state == RowState.FAILED).count();
        var selected = entries.stream().filter(entry -> entry.selected && entry.canConvert()).toList();
        var activeBatch = conversionWorker != null ? conversionWorker.entries : selected;
        var totalBytes = activeBatch.stream().mapToLong(entry -> Math.max(1, entry.inspection.audioSize())).sum();
        var completedBytes = activeBatch.stream()
                .mapToLong(entry -> Math.max(1, entry.inspection.audioSize()) * entry.progress / 100)
                .sum();
        var percent = totalBytes == 0 ? 0 : (int) Math.min(100, completedBytes * 100 / totalBytes);
        overallProgress.setValue(percent);

        if (entries.isEmpty()) {
            summaryLabel.setText(detectWorker != null ? "正在检测网易云目录…"
                    : scanWorker != null ? "正在扫描文件…" : "未添加文件");
            return;
        }
        var summary = "已选 " + selected.size() + " / " + entries.size() + " 个";
        if (table != null && !conversionFilter.getText().isBlank()) {
            summary += "（筛选显示 " + table.getRowCount() + " 个）";
        }
        if (success > 0 || failed > 0) {
            summary += "  ·  完成 " + success + (failed > 0 ? "，失败 " + failed : "");
        } else if (scanWorker != null || detectWorker != null) {
            summary += "  ·  正在检测";
        }
        summaryLabel.setText(summary);
    }

    private static String defaultOutputPath() {
        return Path.of(System.getProperty("user.home"), "Music", "NCM Output").toString();
    }

    private static String formatBytes(long bytes) {
        return FileSize.format(bytes);
    }

    private static String elide(String value, int limit) {
        if (value.length() <= limit) {
            return value;
        }
        var end = Math.max(8, limit / 3);
        return value.substring(0, limit - end - 1) + "…" + value.substring(value.length() - end);
    }

    private enum RowState {
        READY("待转换", DarkTheme.MUTED, DarkTheme.ELEVATED),
        QUEUED("排队中", DarkTheme.MUTED, DarkTheme.ELEVATED),
        CONVERTING("转换中", DarkTheme.PRIMARY_HOVER, DarkTheme.SELECTION),
        DONE("已完成", DarkTheme.SUCCESS, DarkTheme.SUCCESS_BG),
        SKIPPED("已跳过", DarkTheme.WARNING, DarkTheme.WARNING_BG),
        FAILED("失败", DarkTheme.DANGER, DarkTheme.DANGER_BG),
        CANCELLED("已取消", DarkTheme.MUTED, DarkTheme.ELEVATED),
        UNSUPPORTED("不支持", DarkTheme.DANGER, DarkTheme.DANGER_BG);

        private final String text;
        private final Color fg;
        private final Color bg;

        RowState(String text, Color fg, Color bg) {
            this.text = text;
            this.fg = fg;
            this.bg = bg;
        }
    }

    private final class FileEntry {
        private final Path source;
        private final NcmFileIO.Inspection inspection;
        private final Path inputRoot;
        private boolean selected;
        private boolean sourceRemoved;
        private RowState state;
        private int progress;
        private String message;
        private Path output;

        private FileEntry(Path source, NcmFileIO.Inspection inspection, Path inputRoot) {
            this.source = source;
            this.inspection = inspection;
            this.inputRoot = inputRoot;
            selected = inspection.convertible();
            state = inspection.convertible() ? RowState.READY : RowState.UNSUPPORTED;
            message = inspection.detail();
        }

        private boolean canConvert() {
            return inspection.convertible() && !sourceRemoved;
        }

        private void update(RowState state, int progress, String message, Path output) {
            this.state = state;
            this.progress = Math.max(0, Math.min(100, progress));
            this.message = message;
            this.output = output;
        }
    }

    private final class FileTableModel extends AbstractTableModel {
        private final String[] columns = {"", "文件", "容器类型", "音频", "封面", "大小", "状态"};
        private final List<FileEntry> entries = new ArrayList<>();

        @Override public int getRowCount() { return entries.size(); }
        @Override public int getColumnCount() { return columns.length; }
        @Override public String getColumnName(int column) { return columns[column]; }

        @Override
        public Class<?> getColumnClass(int column) {
            return switch (column) {
                case 0 -> Boolean.class;
                case 1 -> FileEntry.class;
                case 5 -> Long.class;
                case 6 -> RowState.class;
                default -> String.class;
            };
        }

        @Override
        public boolean isCellEditable(int row, int column) {
            return column == 0 && !busy() && entries.get(row).canConvert();
        }

        @Override
        public Object getValueAt(int row, int column) {
            var entry = entries.get(row);
            return switch (column) {
                case 0 -> entry.selected;
                case 1 -> entry;
                case 2 -> entry.inspection.profile().toString();
                case 3 -> entry.inspection.audioFormat().toUpperCase(Locale.ROOT);
                case 4 -> entry.inspection.coverFormat().isBlank() ? "—" : entry.inspection.coverFormat().toUpperCase(Locale.ROOT);
                case 5 -> entry.inspection.sourceSize();
                case 6 -> entry.state;
                default -> "";
            };
        }

        @Override
        public void setValueAt(Object value, int row, int column) {
            if (column == 0 && value instanceof Boolean selected) {
                entries.get(row).selected = selected;
                fireTableCellUpdated(row, column);
                updateControls();
            }
        }

        private FileEntry entryAt(int row) { return entries.get(row); }
        private List<FileEntry> entries() { return List.copyOf(entries); }

        private void add(FileEntry entry) {
            var index = entries.size();
            entries.add(entry);
            fireTableRowsInserted(index, index);
        }

        private boolean hasSelected() {
            return entries.stream().anyMatch(entry -> entry.selected);
        }

        private boolean hasConvertible() {
            return entries.stream().anyMatch(FileEntry::canConvert);
        }

        private boolean allSelectableChecked() {
            var selectable = entries.stream().filter(FileEntry::canConvert).toList();
            return !selectable.isEmpty() && selectable.stream().allMatch(entry -> entry.selected);
        }

        private List<FileEntry> convertibleSelected() {
            return entries.stream().filter(entry -> entry.selected && entry.canConvert()).toList();
        }

        private List<FileEntry> removeSelected() {
            var removed = entries.stream().filter(entry -> entry.selected).toList();
            entries.removeIf(entry -> entry.selected);
            fireTableDataChanged();
            return removed;
        }

        private void removeEntry(FileEntry target) {
            if (entries.remove(target)) {
                fireTableDataChanged();
            }
        }

        private void clear() {
            entries.clear();
            fireTableDataChanged();
        }

        private void toggleAll() {
            var selectable = entries.stream().filter(FileEntry::canConvert).toList();
            var select = selectable.stream().anyMatch(entry -> !entry.selected);
            selectable.forEach(entry -> entry.selected = select);
            fireTableDataChanged();
            updateControls();
        }

        private void refresh() {
            fireTableDataChanged();
            updateSummary();
        }
    }

    private final class FileRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focused, int row, int column) {
            putClientProperty("html.disable", Boolean.TRUE);
            var label = (JLabel) super.getTableCellRendererComponent(table, value, selected, false, row, column);
            var entry = (FileEntry) value;
            label.setText(elide(entry.source.getFileName().toString(), 58));
            label.setForeground(selected ? table.getSelectionForeground() : DarkTheme.TEXT);
            label.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
            return label;
        }
    }

    private static final class FormatBadgeRenderer implements TableCellRenderer {
        private final JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        private final UiStyle.PillLabel pill = new UiStyle.PillLabel("", DarkTheme.MUTED, DarkTheme.ELEVATED);

        private FormatBadgeRenderer() {
            panel.setBorder(BorderFactory.createEmptyBorder(11, 10, 11, 6));
            panel.add(pill);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focused, int row, int column) {
            var text = value == null ? "—" : value.toString();
            pill.setText(text);
            if ("FLAC".equalsIgnoreCase(text)) {
                pill.setColors(DarkTheme.PRIMARY_HOVER, DarkTheme.SELECTION);
            } else {
                pill.setColors(DarkTheme.MUTED, DarkTheme.ELEVATED);
            }
            panel.setBackground(selected ? table.getSelectionBackground() : table.getBackground());
            return panel;
        }
    }

    private final class StatusRenderer implements TableCellRenderer {
        private final JPanel panel = new JPanel(new BorderLayout(0, 4));
        private final JPanel pillWrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        private final UiStyle.PillLabel badge = new UiStyle.PillLabel("", DarkTheme.MUTED, DarkTheme.ELEVATED);
        private final JProgressBar progress = new JProgressBar(0, 100);

        private StatusRenderer() {
            panel.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 12));
            pillWrap.setOpaque(false);
            pillWrap.add(badge);
            progress.setPreferredSize(new Dimension(110, 4));
            progress.setBorderPainted(false);
            panel.add(pillWrap, BorderLayout.CENTER);
            panel.add(progress, BorderLayout.SOUTH);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focused, int row, int column) {
            var entry = tableModel.entryAt(table.convertRowIndexToModel(row));
            badge.setText(entry.state.text + (entry.state == RowState.CONVERTING ? " " + entry.progress + "%" : ""));
            badge.setColors(entry.state.fg, entry.state.bg);
            progress.setValue(entry.progress);
            progress.setVisible(entry.state == RowState.CONVERTING);
            panel.setBackground(selected ? table.getSelectionBackground() : table.getBackground());
            return panel;
        }
    }

    private record ProgressUpdate(FileEntry entry, RowState state, int progress, String message, Path output, boolean sourceRemoved) {
        private ProgressUpdate(FileEntry entry, RowState state, int progress, String message, Path output) {
            this(entry, state, progress, message, output, false);
        }
    }

    private final class ConversionWorker extends SwingWorker<Void, ProgressUpdate> {
        private static final int MAX_CONCURRENCY = 4;
        private final List<FileEntry> entries;
        private final Path targetDirectory;
        private final ProcessingOptions options;
        private final DownloadCancellation cancellation = new DownloadCancellation();
        private final Set<DownloadCancellation> activeCancellations = ConcurrentHashMap.newKeySet();
        private final AudioProcessingService processing = new AudioProcessingService(currentSession);
        private Path playlistFile;
        private String playlistWarning;
        private String preflightError;
        private boolean coversOnly;
        private volatile boolean cancellationRequested;
        private volatile Thread coordinatorThread;
        private volatile ExecutorService pool;
        private final AtomicBoolean anySucceeded = new AtomicBoolean();

        private ConversionWorker(List<FileEntry> entries, Path targetDirectory, ProcessingOptions options) {
            this.entries = List.copyOf(entries);
            this.targetDirectory = targetDirectory;
            this.options = options;
        }

        @Override
        protected Void doInBackground() {
            coordinatorThread = Thread.currentThread();
            int concurrency = Math.max(1, Math.min(MAX_CONCURRENCY,
                    Math.min(entries.size(), Runtime.getRuntime().availableProcessors())));
            var orderedOutputs = new AtomicReferenceArray<AudioResult>(entries.size());
            try {
                if (!coversOnly) {
                    long totalBytes = entries.stream().mapToLong(e -> e.inspection.audioSize()).sum();
                    long temporaryBytes = options.needsTags() || options.exportCover()
                            ? entries.stream()
                                    .mapToLong(e -> e.inspection.audioSize())
                                    .boxed()
                                    .sorted(Comparator.reverseOrder())
                                    .limit(concurrency)
                                    .mapToLong(Long::longValue)
                                    .sum()
                            : 0;
                    try {
                        OutputPlanner.preflightBatch(targetDirectory, totalBytes, temporaryBytes);
                    } catch (Exception exception) {
                        preflightError = MusicException.describe(exception);
                        return null;
                    }
                    if (options.enrich() && currentSession != null && currentSession.account() != null) {
                        try {
                            var rawMeta = entries.stream()
                                    .map(e -> TrackMetadata.fromNcm(e.inspection.metadata()))
                                    .toList();
                            processing.prefetchMetadata(rawMeta, cancellation);
                        } catch (Exception ignored) {
                        }
                    }
                }

                var executor = Executors.newFixedThreadPool(concurrency, runnable -> {
                    var thread = new Thread(runnable, "ncm-convert");
                    thread.setDaemon(true);
                    return thread;
                });
                pool = executor;
                if (cancellationRequested) {
                    executor.shutdownNow();
                    return null;
                }

                var futures = new ArrayList<Future<?>>(entries.size());
                for (int i = 0; i < entries.size(); i++) {
                    final int index = i;
                    futures.add(executor.submit(() -> convertSingle(index, orderedOutputs)));
                }

                executor.shutdown();
                for (var future : futures) {
                    if (cancellationRequested) break;
                    try {
                        future.get();
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        break;
                    } catch (CancellationException | ExecutionException ignored) {
                    }
                }
                if (cancellationRequested) {
                    executor.shutdownNow();
                }

                if (options.playlist() && !cancellationRequested && !coversOnly && preflightError == null) {
                    var outputs = new ArrayList<AudioResult>(entries.size());
                    for (int i = 0; i < orderedOutputs.length(); i++) {
                        var item = orderedOutputs.get(i);
                        if (item != null) outputs.add(item);
                    }
                    try {
                        playlistFile = OutputPlanner.writePlaylist(targetDirectory, "本地转换", outputs, options.conflictPolicy());
                    } catch (Exception exception) {
                        playlistWarning = "M3U8 未保存：" + exception.getMessage();
                    }
                }
                return null;
            } finally {
                if (pool != null) {
                    pool.shutdownNow();
                    pool = null;
                }
                coordinatorThread = null;
            }
        }

        private void convertSingle(int index, AtomicReferenceArray<AudioResult> orderedOutputs) {
            var entry = entries.get(index);
            if (cancellationRequested) {
                publish(new ProgressUpdate(entry, RowState.CANCELLED, 0, "已取消", null));
                return;
            }
            var taskCancellation = new DownloadCancellation();
            activeCancellations.add(taskCancellation);
            if (cancellationRequested) {
                taskCancellation.cancel();
            }
            publish(new ProgressUpdate(entry, RowState.CONVERTING, 0, coversOnly ? "正在导出封面" : "正在转换", null));
            var lastProgress = new int[]{-1};
            try {
                var context = new OutputPlanner.Context(targetDirectory, "本地转换", index + 1, entry.source, entry.inputRoot);
                var result = coversOnly
                        ? processing.exportCover(entry.source, context, options, taskCancellation)
                        : processing.convert(entry.source, context, options, taskCancellation, (completed, total) -> {
                            if (cancellationRequested) {
                                taskCancellation.cancel();
                                Thread.currentThread().interrupt();
                            }
                            var percent = total == 0 ? 100 : (int) Math.min(100, completed * 100 / total);
                            if (percent != lastProgress[0]) {
                                lastProgress[0] = percent;
                                publish(new ProgressUpdate(entry, RowState.CONVERTING, percent, "正在转换", null));
                            }
                        }, null);
                orderedOutputs.set(index, result);
                if (result.outcome() == AudioResult.Outcome.SKIPPED) {
                    publish(new ProgressUpdate(entry, RowState.SKIPPED, 100, "目标文件已存在", result.file()));
                } else {
                    anySucceeded.set(true);
                    var message = result.warningText().isBlank() ? "已完成" : "已完成；" + result.warningText();
                    boolean removed = false;
                    var cleanupNote = cleanupSourceIfNeeded(entry.source, result);
                    if (cleanupNote != null) {
                        removed = cleanupNote.removed();
                        message += "；" + cleanupNote.note();
                    }
                    publish(new ProgressUpdate(entry, RowState.DONE, 100, message, result.file(), removed));
                }
            } catch (CancellationException exception) {
                publish(new ProgressUpdate(entry, RowState.CANCELLED, entry.progress, "已取消", null));
            } catch (Exception exception) {
                if (cancellationRequested || taskCancellation.isCancelled()) {
                    publish(new ProgressUpdate(entry, RowState.CANCELLED, entry.progress, "已取消", null));
                } else {
                    publish(new ProgressUpdate(entry, RowState.FAILED, entry.progress, exception.getMessage(), null));
                }
            } finally {
                activeCancellations.remove(taskCancellation);
            }
        }

        private record CleanupResult(boolean removed, String note) { }

        private CleanupResult cleanupSourceIfNeeded(Path source, AudioResult result) {
            if (coversOnly || cancellationRequested
                    || options.sourceCleanup() == ProcessingOptions.SourceCleanup.KEEP
                    || result.outcome() != AudioResult.Outcome.WRITTEN) {
                return null;
            }
            if (options.writesNeteaseLink(result.format()) && result.warnings().stream().anyMatch(w ->
                    w.code() == AudioResult.WarningCode.NETEASE_LINK || w.code() == AudioResult.WarningCode.TAGS)) {
                return new CleanupResult(false, "标签未确认，已保留原文件");
            }
            try {
                var target = result.file();
                if (target == null || !Files.isRegularFile(target) || Files.size(target) <= 0) {
                    return new CleanupResult(false, "输出文件未确认，已保留原文件");
                }
                if (Files.exists(source) && Files.isSameFile(source, target)) {
                    return null;
                }
                if (options.sourceCleanup() == ProcessingOptions.SourceCleanup.TRASH) {
                    if (ProcessingOptionsPanel.trashSupported()
                            && Desktop.getDesktop().moveToTrash(source.toFile())) {
                        return new CleanupResult(true, "原文件已移入回收站");
                    }
                    return new CleanupResult(false, "系统不支持移入回收站，已保留原文件");
                }
                if (options.sourceCleanup() == ProcessingOptions.SourceCleanup.DELETE) {
                    Files.deleteIfExists(source);
                    return new CleanupResult(true, "原文件已删除");
                }
            } catch (IOException | RuntimeException exception) {
                return new CleanupResult(false, "原文件未清理：" + exception.getMessage());
            }
            return null;
        }

        private void requestCancellation() {
            cancellationRequested = true;
            cancellation.cancel();
            activeCancellations.forEach(DownloadCancellation::cancel);
            var activePool = pool;
            if (activePool != null) {
                activePool.shutdownNow();
            }
            var thread = coordinatorThread;
            if (thread != null) {
                thread.interrupt();
            }
        }

        @Override
        protected void process(List<ProgressUpdate> updates) {
            for (var update : updates) {
                if (update.sourceRemoved()) {
                    update.entry.sourceRemoved = true;
                    update.entry.selected = false;
                }
                update.entry.update(update.state, update.progress, update.message, update.output);
            }
            tableModel.refresh();
        }

        @Override
        protected void done() {
            if (preflightError != null) {
                entries.stream()
                        .filter(entry -> entry.state == RowState.QUEUED)
                        .forEach(entry -> entry.update(RowState.READY, 0, entry.inspection.detail(), null));
            } else if (cancellationRequested) {
                entries.stream()
                        .filter(entry -> entry.state == RowState.QUEUED || entry.state == RowState.CONVERTING)
                        .forEach(entry -> entry.update(RowState.CANCELLED, entry.progress, "已取消", null));
            }
            conversionWorker = null;
            tableModel.refresh();
            updateControls();
            if (preflightError != null && !closing) {
                JOptionPane.showMessageDialog(MainWindow.this, preflightError, "无法开始转换", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (playlistFile != null) {
                summaryLabel.setText(summaryLabel.getText() + " · M3U8 已保存");
                summaryLabel.setToolTipText(playlistFile.toString());
            }
            if (playlistWarning != null) {
                summaryLabel.setText(summaryLabel.getText() + " · M3U8 未保存");
                summaryLabel.setToolTipText(playlistWarning);
            }
            if (closing) {
                dispose();
            } else if (!cancellationRequested && anySucceeded.get()) {
                starInvitation.taskSucceeded();
            }
        }
    }
}
