package com.ncmbreaker.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.ncmbreaker.DarkTheme;
import com.ncmbreaker.NcmFileIO;
import com.ncmbreaker.app.AppSettingsStore;
import com.ncmbreaker.audio.AudioProcessingService;
import com.ncmbreaker.audio.OutputPlanner;
import com.ncmbreaker.audio.ProcessingOptions;
import com.ncmbreaker.audio.TrackMetadata;
import com.ncmbreaker.download.DownloadCancellation;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;

public final class ProcessingOptionsPanel extends JPanel implements Scrollable {
    public record PreviewItem(TrackMetadata metadata, Path source, Path inputRoot, String format, int index) { }

    private final JCheckBox tags = check("写入歌曲信息");
    private final JCheckBox cover = check("嵌入专辑封面");
    private final JCheckBox neteaseLink = check("保留网易云音乐关联信息");
    private final JCheckBox enrich = check("联网补全歌曲与专辑资料");
    private final JComboBox<String> tagPolicy = new JComboBox<>(new String[]{"仅补缺失字段", "覆盖已有字段"});
    private final JCheckBox saveLyrics = check("保存同名 LRC");
    private final JCheckBox embedLyrics = check("内嵌歌词标签");
    private final JCheckBox translation = check("包含歌词译文");
    private final JCheckBox romanization = check("包含罗马音译");
    private final JCheckBox exportCover = check("导出独立封面文件");
    private final JComboBox<String> coverMode = new JComboBox<>(new String[]{"与音频同名", "按专辑保存"});
    private final JPanel coverModeRow;
    private final JCheckBox playlist = check("生成 M3U8 播放列表");
    private final JComboBox<ProcessingOptions.SourceCleanup> sourceCleanup =
            new JComboBox<>(ProcessingOptions.SourceCleanup.values());
    private final JTextField directory = new JTextField();
    private final JComboBox<ProcessingOptions.Layout> layout = new JComboBox<>();
    private final JComboBox<String> conflict = new JComboBox<>(new String[]{"自动添加编号", "跳过已有文件", "覆盖已有文件"});
    private final JTextField template = new JTextField();
    private final JPanel templateRow;
    private final JTextArea preview = text(3);
    private final JLabel problem = new JLabel(" ");
    private final List<Runnable> listeners = new ArrayList<>();
    private final String collection;
    private final boolean conversion;
    private List<PreviewItem> items;
    private List<PreviewItem> originalItems;
    private AudioProcessingService preparation;
    private SwingWorker<List<PreviewItem>, Void> metadataWorker;
    private DownloadCancellation metadataCancellation;
    private long metadataGeneration;
    private String metadataNotice = "";
    private final IdentityHashMap<Component, Boolean> enabledBeforeBusy = new IdentityHashMap<>();
    private String quality = "";
    private String downloadFormat = "flac";
    private boolean initializing = true;

    public ProcessingOptionsPanel(ProcessingOptions initial, Path destination, List<PreviewItem> items,
                                  String collection, boolean conversion, boolean online, boolean batch) {
        super();
        this.items = List.copyOf(items);
        this.originalItems = this.items;
        this.collection = collection;
        this.conversion = conversion;

        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(2, 0, 4, 2));

        tags.setSelected(initial.tags());
        cover.setSelected(initial.cover());
        neteaseLink.setSelected(initial.neteaseLink());
        neteaseLink.setToolTipText("将歌曲关联信息保存在 MP3 或 FLAC 文件中，便于网易云音乐客户端识别对应歌曲");
        enrich.setSelected(initial.enrich());
        tagPolicy.setSelectedIndex(initial.replaceExisting() ? 1 : 0);
        saveLyrics.setSelected(initial.saveLyrics());
        embedLyrics.setSelected(initial.embedLyrics());
        translation.setSelected(initial.translation());
        romanization.setSelected(initial.romanization());
        exportCover.setSelected(initial.exportCover());
        coverMode.setSelectedIndex(initial.albumCover() ? 1 : 0);
        playlist.setSelected(initial.playlist());
        playlist.setVisible(batch);
        sourceCleanup.setSelectedItem(conversion ? initial.sourceCleanup() : ProcessingOptions.SourceCleanup.KEEP);
        if (conversion && !trashSupported()) {
            sourceCleanup.setToolTipText("当前系统环境不支持回收站操作，选择“移入系统回收站”时将保留原文件");
        }

        UiStyle.textField(directory);
        UiStyle.textField(template);
        directory.setText(destination.toAbsolutePath().normalize().toString());

        for (var choice : ProcessingOptions.Layout.values()) {
            if ((conversion || !batch) && choice == ProcessingOptions.Layout.SHARED) continue;
            if (!conversion && choice == ProcessingOptions.Layout.SOURCE) continue;
            if (!conversion && !batch && collection.isBlank() && choice == ProcessingOptions.Layout.PLAYLIST) continue;
            layout.addItem(choice);
        }
        var initialLayout = initial.layout();
        boolean availableLayout = false;
        for (int index = 0; index < layout.getItemCount(); index++) {
            availableLayout |= layout.getItemAt(index) == initialLayout;
        }
        layout.setSelectedItem(availableLayout ? initialLayout : ProcessingOptions.Layout.CURRENT);
        conflict.setSelectedIndex(initial.conflictPolicy().ordinal());
        template.setText(initial.template());
        template.setToolTipText("可用变量：{artist} {albumArtist} {album} {title} {track} {disc} {index} {playlist} {id} {quality} {format}");

        if (!online) {
            for (var checkbox : List.of(enrich, saveLyrics, embedLyrics)) {
                checkbox.setSelected(false);
                checkbox.setEnabled(false);
                checkbox.setToolTipText("登录网易云账号后可用");
            }
        }

        // Card 1: 保存位置与命名
        var saveCard = sectionCard("保存与命名");
        var directoryRow = new JPanel(new BorderLayout(8, 0));
        directoryRow.setOpaque(false);
        directoryRow.add(directory, BorderLayout.CENTER);
        var browse = UiStyle.button("浏览", UiIcons.folder());
        browse.addActionListener(event -> {
            Path current;
            try { current = directory(); } catch (RuntimeException exception) { current = destination; }
            var chooser = new JFileChooser(AppSettingsStore.existingDirectory(current));
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                directory.setText(chooser.getSelectedFile().getAbsolutePath());
            }
        });
        directoryRow.add(browse, BorderLayout.EAST);
        saveCard.add(labeled("保存目录", directoryRow));
        saveCard.add(pair(labeled("目录与文件名", layout), labeled("同名文件处理", conflict)));
        templateRow = labeled("命名模板", template);
        saveCard.add(templateRow);

        var previewHeader = new JPanel(new BorderLayout());
        previewHeader.setOpaque(false);
        previewHeader.setAlignmentX(LEFT_ALIGNMENT);
        previewHeader.setBorder(BorderFactory.createEmptyBorder(6, 0, 4, 0));
        var previewCaption = new JLabel("预计输出预览");
        previewCaption.setForeground(DarkTheme.MUTED);
        previewCaption.setFont(previewCaption.getFont().deriveFont(12f));
        previewHeader.add(previewCaption, BorderLayout.WEST);
        var allBtn = UiStyle.ghostButton("查看全部", null);
        allBtn.setFont(allBtn.getFont().deriveFont(12f));
        allBtn.setMargin(new Insets(2, 8, 2, 8));
        allBtn.addActionListener(event -> showAll());
        previewHeader.add(allBtn, BorderLayout.EAST);
        saveCard.add(previewHeader);

        preview.setFocusable(true);
        preview.setForeground(DarkTheme.MUTED);
        preview.setFont(preview.getFont().deriveFont(12f));
        preview.setBorder(BorderFactory.createEmptyBorder(7, 10, 7, 10));
        var previewWrap = new JPanel(new BorderLayout());
        previewWrap.setAlignmentX(LEFT_ALIGNMENT);
        previewWrap.putClientProperty(FlatClientProperties.STYLE,
                "arc: 8; background: #14171D; border: 1,1,1,1,#262B35");
        var previewScroll = UiStyle.scrollPane(preview);
        previewScroll.getViewport().setBackground(DarkTheme.SURFACE_SOFT);
        previewScroll.setPreferredSize(new Dimension(0, 52));
        previewWrap.add(previewScroll, BorderLayout.CENTER);
        saveCard.add(previewWrap);
        add(saveCard);
        add(Box.createVerticalStrut(8));

        // Card 2: 标签、封面与歌词
        var metaCard = sectionCard("标签与歌词" + (!online ? "（联网项需先登录）" : ""));
        metaCard.add(pair(tags, cover));
        metaCard.add(pair(saveLyrics, embedLyrics));
        metaCard.add(pair(neteaseLink, enrich));
        add(metaCard);
        add(Box.createVerticalStrut(8));

        // Card 3: 可折叠高级选项
        boolean hasNonDefaultAdvanced = initial.replaceExisting() || initial.translation()
                || initial.romanization() || initial.exportCover() || (batch && initial.playlist())
                || (conversion && initial.sourceCleanup() != ProcessingOptions.SourceCleanup.KEEP);
        var advCard = UiStyle.card(new BorderLayout());
        advCard.setAlignmentX(LEFT_ALIGNMENT);
        advCard.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));

        var advBody = new JPanel();
        advBody.setLayout(new BoxLayout(advBody, BoxLayout.Y_AXIS));
        advBody.setOpaque(false);
        advBody.setBorder(BorderFactory.createEmptyBorder(8, 2, 4, 2));
        if (conversion) {
            advBody.add(labeled("转换成功后原文件处理", sourceCleanup));
        }
        advBody.add(labeled("已有标签内容", tagPolicy));
        advBody.add(pair(translation, romanization));
        advBody.add(row(exportCover));
        coverModeRow = labeled("独立封面命名", coverMode);
        advBody.add(coverModeRow);
        if (batch) {
            advBody.add(row(playlist));
        }
        advBody.setVisible(hasNonDefaultAdvanced);

        var advToggle = UiStyle.ghostButton(
                conversion ? "高级选项（原文件清理、歌词附注、独立封面、M3U8 列表）"
                        : "高级选项（歌词附注、独立封面、M3U8 列表）",
                hasNonDefaultAdvanced ? UiIcons.chevronDown() : UiIcons.chevronRight());
        advToggle.setHorizontalAlignment(SwingConstants.LEFT);
        advToggle.setForeground(DarkTheme.TEXT);
        advToggle.addActionListener(event -> {
            boolean next = !advBody.isVisible();
            advBody.setVisible(next);
            advToggle.setIcon(next ? UiIcons.chevronDown() : UiIcons.chevronRight());
            revalidate();
            repaint();
        });
        advCard.add(advToggle, BorderLayout.NORTH);
        advCard.add(advBody, BorderLayout.CENTER);
        add(advCard);

        problem.setForeground(DarkTheme.MUTED);
        problem.setFont(problem.getFont().deriveFont(12f));
        problem.putClientProperty("html.disable", Boolean.TRUE);
        var problemRow = row(problem);
        problemRow.setBorder(BorderFactory.createEmptyBorder(6, 4, 0, 4));
        add(problemRow);

        for (var checkbox : List.of(tags, cover, neteaseLink, enrich, saveLyrics, embedLyrics, translation, romanization, exportCover, playlist)) {
            checkbox.addActionListener(event -> changed());
        }
        enrich.addActionListener(event -> refreshMetadata());
        for (var combo : List.of(sourceCleanup, tagPolicy, coverMode, layout, conflict)) {
            UiStyle.comboBox(combo);
            combo.addActionListener(event -> changed());
        }
        var listener = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { changed(); }
            @Override public void removeUpdate(DocumentEvent event) { changed(); }
            @Override public void changedUpdate(DocumentEvent event) { changed(); }
        };
        directory.getDocument().addDocumentListener(listener);
        template.getDocument().addDocumentListener(listener);
        initializing = false;
        changed();
    }

    private static JPanel sectionCard(String heading) {
        var card = UiStyle.card(null);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setAlignmentX(LEFT_ALIGNMENT);
        card.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        var label = new JLabel(heading);
        label.setFont(label.getFont().deriveFont(Font.BOLD, 13f));
        label.setForeground(DarkTheme.TEXT);
        label.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 4));
        var titleWrap = new JPanel(new BorderLayout());
        titleWrap.setOpaque(false);
        titleWrap.setAlignmentX(LEFT_ALIGNMENT);
        titleWrap.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
        titleWrap.add(label, BorderLayout.WEST);
        card.add(titleWrap);
        return card;
    }

    public void addChangeListener(Runnable listener) { listeners.add(listener); }
    public void setQuality(String quality, String format) { this.quality = quality; this.downloadFormat = format; changed(); }
    public void setItems(List<PreviewItem> items) {
        var next = List.copyOf(items);
        if (originalItems.equals(next)) return;
        originalItems = next;
        this.items = next;
        refreshMetadata();
        changed();
    }
    public List<PreviewItem> items() { return List.copyOf(items); }
    public void setPreparationService(AudioProcessingService service) {
        if (preparation == service) return;
        preparation = service;
        refreshMetadata();
    }
    public ProcessingOptions preferences() { return options().withPlaylist(playlist.isSelected()); }

    public void close() {
        metadataGeneration++;
        if (metadataCancellation != null) metadataCancellation.cancel();
        if (metadataWorker != null) metadataWorker.cancel(true);
        metadataWorker = null;
    }

    public void setBusy(boolean busy) {
        if (busy) rememberEnabled(this);
        else {
            enabledBeforeBusy.forEach(Component::setEnabled);
            enabledBeforeBusy.clear();
            changed();
        }
    }

    private void rememberEnabled(Container parent) {
        for (var component : parent.getComponents()) {
            if (component instanceof AbstractButton || component instanceof JComboBox<?> || component instanceof JTextField) {
                enabledBeforeBusy.putIfAbsent(component, component.isEnabled());
                component.setEnabled(false);
            }
            if (component instanceof Container nested) rememberEnabled(nested);
        }
    }

    private void refreshMetadata() {
        close();
        metadataNotice = "";
        items = originalItems;
        if (!enrich.isSelected() || preparation == null) { changed(); return; }
        final ProcessingOptions options;
        try { options = options().metadataOnly(); } catch (RuntimeException exception) { changed(); return; }
        long generation = metadataGeneration;
        var cancellation = new DownloadCancellation();
        metadataCancellation = cancellation;
        var inputs = originalItems;
        metadataWorker = new SwingWorker<>() {
            private final List<String> warnings = new ArrayList<>();
            @Override protected List<PreviewItem> doInBackground() throws Exception {
                var result = new ArrayList<PreviewItem>();
                preparation.prefetchMetadata(inputs.stream().map(PreviewItem::metadata).toList(), cancellation);
                for (var item : inputs) {
                    cancellation.check();
                    var prepared = preparation.prepare(item.metadata(), options, cancellation);
                    prepared.warnings().forEach(warning -> warnings.add(warning.message()));
                    result.add(new PreviewItem(prepared.metadata(), item.source(), item.inputRoot(), item.format(), item.index()));
                }
                return List.copyOf(result);
            }
            @Override protected void done() {
                if (generation != metadataGeneration) return;
                metadataWorker = null;
                try {
                    items = get();
                    metadataNotice = warnings.isEmpty() ? "歌曲资料已补全" : "部分歌曲资料未取得";
                    problem.setToolTipText(warnings.isEmpty() ? null : String.join("；", warnings.stream().distinct().toList()));
                } catch (java.util.concurrent.CancellationException ignored) {
                } catch (Exception exception) {
                    metadataNotice = "歌曲资料未补全";
                    problem.setToolTipText(exception.getMessage());
                }
                changed();
            }
        };
        metadataWorker.execute();
        changed();
    }

    public Path directory() {
        if (directory.getText().isBlank()) throw new IllegalArgumentException("请选择保存目录");
        return Path.of(directory.getText().strip()).toAbsolutePath().normalize();
    }

    public ProcessingOptions options() {
        var cleanup = conversion && sourceCleanup.getSelectedItem() instanceof ProcessingOptions.SourceCleanup value
                ? value : ProcessingOptions.SourceCleanup.KEEP;
        var value = new ProcessingOptions(tags.isSelected(), cover.isSelected(), enrich.isSelected(), tagPolicy.getSelectedIndex() == 1,
                saveLyrics.isSelected(), embedLyrics.isSelected(), translation.isSelected(), romanization.isSelected(),
                exportCover.isSelected(), coverMode.getSelectedIndex() == 1, playlist.isVisible() && playlist.isSelected(),
                (ProcessingOptions.Layout) layout.getSelectedItem(), template.getText(),
                NcmFileIO.ConflictPolicy.values()[conflict.getSelectedIndex()], cleanup, neteaseLink.isSelected());
        OutputPlanner.validate(value);
        return value;
    }

    public static boolean trashSupported() {
        try {
            return Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH);
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    public String validation() {
        if (metadataWorker != null) return "正在补全歌曲资料";
        try { directory(); options(); return ""; } catch (RuntimeException exception) { return exception.getMessage(); }
    }

    private List<String> paths(boolean absolute) {
        var options = options();
        var result = new ArrayList<String>();
        var planned = new HashSet<Path>();
        var companions = new ArrayList<String>();
        if (options.saveLyrics()) companions.add(".lrc");
        if (options.exportCover() && !options.albumCover()) { companions.add(".jpg"); companions.add(".png"); }
        for (var item : items) {
            var context = new OutputPlanner.Context(directory(), collection, item.index(), item.source(), item.inputRoot());
            var desired = OutputPlanner.path(context, item.metadata(), quality, conversion ? item.format() : downloadFormat, options);
            var path = OutputPlanner.previewPath(desired, options.conflictPolicy(), planned, companions);
            result.add((absolute ? path : context.directory().relativize(path))
                    + (options.conflictPolicy() == NcmFileIO.ConflictPolicy.SKIP && Files.exists(path) ? "（已存在，将跳过）" : ""));
            if (options.saveLyrics()) {
                var lyric = OutputPlanner.companion(path, ".lrc");
                result.add("  " + (absolute ? lyric : context.directory().relativize(lyric)));
            }
        }
        if (options.playlist()) {
            var name = OutputPlanner.safeName(collection.isBlank() ? "歌单" : collection) + ".m3u8";
            result.add(absolute ? directory().resolve(name).toString() : name);
        }
        return result;
    }

    private void changed() {
        if (initializing) return;
        boolean lyrics = saveLyrics.isSelected() || embedLyrics.isSelected();
        translation.setEnabled(lyrics);
        romanization.setEnabled(lyrics);
        tagPolicy.setEnabled(tags.isSelected() || cover.isSelected() || embedLyrics.isSelected());
        coverMode.setEnabled(exportCover.isSelected());
        coverModeRow.setVisible(exportCover.isSelected());
        boolean shared = layout.getSelectedItem() == ProcessingOptions.Layout.SHARED;
        if (shared && !playlist.isSelected()) playlist.setSelected(true);
        playlist.setEnabled(!shared);
        templateRow.setVisible(layout.getSelectedItem() == ProcessingOptions.Layout.CUSTOM);
        try {
            var paths = paths(false);
            preview.setText(String.join("\n", paths.stream().limit(3).toList())
                    + (paths.size() > 3 ? "\n… 另有 " + (paths.size() - 3) + " 个输出路径" : ""));
            problem.setForeground(DarkTheme.MUTED);
            problem.setText(metadataWorker != null ? "正在补全歌曲资料…" : metadataNotice.isBlank() ? " " : metadataNotice);
        } catch (RuntimeException exception) {
            preview.setText("");
            problem.setForeground(DarkTheme.DANGER);
            problem.setText(exception.getMessage());
        }
        preview.setCaretPosition(0);
        revalidate();
        listeners.forEach(Runnable::run);
    }

    private void showAll() {
        try {
            var area = text(12);
            area.setText(String.join("\n\n", paths(true)));
            area.setFocusable(true);
            var scroll = UiStyle.scrollPane(area);
            scroll.setPreferredSize(new Dimension(620, 340));
            JOptionPane.showMessageDialog(this, scroll, "预计输出文件", JOptionPane.PLAIN_MESSAGE);
        } catch (RuntimeException exception) {
            JOptionPane.showMessageDialog(this, exception.getMessage(), "输出设置", JOptionPane.WARNING_MESSAGE);
        }
    }

    private static JCheckBox check(String title) {
        var check = new JCheckBox(title);
        check.setOpaque(false);
        return check;
    }

    private static JPanel row(JComponent component) {
        var panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        panel.add(component, BorderLayout.WEST);
        panel.setAlignmentX(LEFT_ALIGNMENT);
        panel.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
        return panel;
    }

    private static JPanel pair(JComponent first, JComponent second) {
        var panel = new JPanel(new GridLayout(1, 2, 12, 0));
        panel.setOpaque(false);
        panel.add(first);
        panel.add(second);
        panel.setAlignmentX(LEFT_ALIGNMENT);
        panel.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
        return panel;
    }

    private static JPanel labeled(String text, JComponent field) {
        var panel = new JPanel(new BorderLayout(0, 4));
        panel.setOpaque(false);
        var label = new JLabel(text);
        label.setForeground(DarkTheme.MUTED);
        label.setFont(label.getFont().deriveFont(12f));
        label.setLabelFor(field);
        panel.add(label, BorderLayout.NORTH);
        panel.add(field, BorderLayout.CENTER);
        panel.setAlignmentX(LEFT_ALIGNMENT);
        panel.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
        return panel;
    }

    private static JTextArea text(int rows) {
        var text = new JTextArea(rows, 0);
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setFont(UIManager.getFont("Label.font"));
        text.setOpaque(false);
        return text;
    }

    @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
    @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 18; }
    @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
        return Math.max(18, (orientation == SwingConstants.VERTICAL ? visible.height : visible.width) - 18);
    }
    @Override public boolean getScrollableTracksViewportWidth() { return true; }
    @Override public boolean getScrollableTracksViewportHeight() { return false; }
}
