package com.ncmbreaker.ui.music;

import com.ncmbreaker.DarkTheme;
import com.ncmbreaker.app.AppSettingsStore;
import com.ncmbreaker.audio.AudioProcessingService;
import com.ncmbreaker.audio.AudioResult;
import com.ncmbreaker.audio.OutputPlanner;
import com.ncmbreaker.audio.ProcessingOptions;
import com.ncmbreaker.audio.TrackMetadata;
import com.ncmbreaker.download.DownloadManager;
import com.ncmbreaker.netease.auth.LoginSession;
import com.ncmbreaker.netease.music.AudioQuality;
import com.ncmbreaker.netease.music.MusicException;
import com.ncmbreaker.netease.music.MusicModels.Song;
import com.ncmbreaker.playlist.PlaylistWorkbook;
import com.ncmbreaker.ui.ProcessingOptionsPanel;
import com.ncmbreaker.ui.UiIcons;
import com.ncmbreaker.ui.UiStyle;
import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

final class BatchDownloadDialog extends JDialog {
    record Selection(AudioQuality quality, DownloadManager.Destination destination, ProcessingOptions options,
                     Map<Long, TrackMetadata> metadata, AudioProcessingService processing,
                     List<Song> songs, Map<Long, AudioResult> existing, boolean allowFallback,
                     DownloadManager.QualityFloor floor, Map<Long, Long> sizes) { }
    private SwingWorker<?, ?> worker;

    BatchDownloadDialog(Window owner, DownloadManager.Source source, List<Song> songs, List<Song> order, DownloadManager.Source original,
                        AppSettingsStore store, LoginSession session, DownloadManager.Destination initial,
                        DownloadManager manager, Consumer<Selection> onDownload) {
        super(owner, "批量下载", ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        var root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(DarkTheme.WINDOW);
        root.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));

        var summaryCard = UiStyle.card(new BorderLayout(0, 10));
        summaryCard.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

        var title = new JLabel(source.name());
        title.putClientProperty("html.disable", Boolean.TRUE);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 16f));
        title.setToolTipText(source.name());
        summaryCard.add(title, BorderLayout.NORTH);

        var count = new JLabel("已选 " + songs.size() + " 首歌曲");
        count.setForeground(DarkTheme.MUTED);
        count.setFont(count.getFont().deriveFont(12.5f));
        long missing = songs.stream().filter(song -> !song.detailAvailable()).count();
        if (missing > 0) count.setText(count.getText() + " · " + missing + " 首详情待获取");
        if (source.expectedCount() != source.songs().size()) {
            count.setText(count.getText() + " · 已读取 " + source.songs().size() + " / " + source.expectedCount() + " 首");
        }
        var sizes = new DownloadSizePreview(session, songs);
        var information = new JPanel(new BorderLayout(0, 4));
        information.setOpaque(false);
        information.add(count, BorderLayout.NORTH);
        information.add(sizes, BorderLayout.CENTER);
        summaryCard.add(information, BorderLayout.CENTER);

        var qualityRow = new JPanel(new BorderLayout(12, 0));
        qualityRow.setOpaque(false);
        var qLabel = new JLabel("下载音质");
        qLabel.setForeground(DarkTheme.MUTED);
        qualityRow.add(qLabel, BorderLayout.WEST);
        var quality = new JComboBox<>(AudioQuality.values());
        quality.setName("batch.quality");
        quality.setSelectedItem(store.batchQuality());
        UiStyle.comboBox(quality);
        var minimum = new JComboBox<AudioQuality>();
        minimum.setName("batch.minimumQuality");
        UiStyle.comboBox(minimum);
        var minimumLabel = new JLabel("最低音质");
        minimumLabel.setForeground(DarkTheme.MUTED);
        var tiers = new JPanel(new GridLayout(1, 2, 12, 0));
        tiers.setOpaque(false);
        tiers.add(quality);
        var threshold = new JPanel(new BorderLayout(10, 0));
        threshold.setOpaque(false);
        threshold.add(minimumLabel, BorderLayout.WEST);
        threshold.add(minimum, BorderLayout.CENTER);
        tiers.add(threshold);
        qualityRow.add(tiers, BorderLayout.CENTER);

        var fallback = new JCheckBox("所选音质不可用时自动回退至最高可用音质",
                store.option(AppSettingsStore.Option.QUALITY_FALLBACK));
        fallback.setName("batch.qualityFallback");
        fallback.setOpaque(false);

        var action = new JComboBox<>(new String[]{"低于最低音质时跳过", "低于最低音质时记为失败"});
        action.setName("batch.belowMinimum");
        action.setSelectedIndex(store.option(AppSettingsStore.Option.FAIL_BELOW_MINIMUM) ? 1 : 0);
        UiStyle.comboBox(action);
        var fallbackRow = new JPanel(new BorderLayout(8, 0));
        fallbackRow.setOpaque(false);
        fallbackRow.add(fallback, BorderLayout.CENTER);
        fallbackRow.add(action, BorderLayout.EAST);
        Runnable updateFloor = () -> {
            boolean enabled = fallback.isSelected() && quality.isEnabled();
            minimum.setEnabled(enabled);
            minimumLabel.setEnabled(enabled);
            action.setEnabled(enabled && minimum.getSelectedItem() != AudioQuality.STANDARD);
        };
        fallback.addItemListener(event -> updateFloor.run());
        minimum.addActionListener(event -> updateFloor.run());

        var qualityBlock = new JPanel(new BorderLayout(0, 8));
        qualityBlock.setOpaque(false);
        qualityBlock.add(qualityRow, BorderLayout.NORTH);
        qualityBlock.add(fallbackRow, BorderLayout.SOUTH);
        summaryCard.add(qualityBlock, BorderLayout.SOUTH);
        root.add(summaryCard, BorderLayout.NORTH);

        var previews = new ArrayList<ProcessingOptionsPanel.PreviewItem>();
        var positions = new HashMap<Long, Integer>();
        for (int index = 0; index < order.size(); index++) positions.putIfAbsent(order.get(index).id(), index + 1);
        for (var song : songs) {
            previews.add(new ProcessingOptionsPanel.PreviewItem(TrackMetadata.fromSong(song), null, null, "flac", positions.get(song.id())));
        }
        var collection = original.playlist() == null ? original.name() : PlaylistWorkbook.baseName(original.playlist());
        var processing = new ProcessingOptionsPanel(store.processing(false), initial.baseDirectory(), previews, collection, false, true, true);
        var preparation = new AudioProcessingService(session);
        Runnable updateQuality = () -> {
            var selected = (AudioQuality) quality.getSelectedItem();
            var previous = minimum.getSelectedItem() instanceof AudioQuality value ? value : store.minimumQuality();
            minimum.removeAllItems();
            for (var tier : AudioQuality.values()) if (!selected.below(tier)) minimum.addItem(tier);
            minimum.setSelectedItem(selected.below(previous) ? selected : previous);
            updateFloor.run();
            processing.setQuality(selected.toString(), QualityDialog.previewFormat(selected));
            sizes.setQuality(selected);
        };
        quality.addActionListener(event -> updateQuality.run());
        updateQuality.run();

        var scroll = UiStyle.scrollPane(processing);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        root.add(scroll, BorderLayout.CENTER);

        var footer = new JPanel(new BorderLayout(0, 8));
        footer.setOpaque(false);
        var status = new JLabel(" ");
        status.setForeground(DarkTheme.MUTED);
        status.putClientProperty("html.disable", Boolean.TRUE);
        footer.add(status, BorderLayout.NORTH);

        var subscribe = new JButton("订阅歌单");
        UiStyle.button(subscribe);
        subscribe.setName("batch.subscribe");
        subscribe.setVisible(source == original && source.playlist() != null && source.playlist().playlist().id() > 0
                && source.playlist().type() == com.ncmbreaker.netease.music.MusicModels.CollectionType.PLAYLIST);
        subscribe.addActionListener(event -> {
            try {
                var floor = new DownloadManager.QualityFloor((AudioQuality) minimum.getSelectedItem(), action.getSelectedIndex() == 1);
                var value = new DownloadManager.Subscription(session.account().userId(), source.playlist().playlist().id(),
                        source.name(), processing.directory(), processing.options().forSync(),
                        (AudioQuality) quality.getSelectedItem(), fallback.isSelected(), floor, false, false);
                if (PlaylistSubscriptions.configure(this, manager, value)) {
                    status.setForeground(DarkTheme.SUCCESS);
                    status.setText("已订阅整个歌单，可在「我的订阅」中同步");
                }
            } catch (RuntimeException exception) {
                status.setForeground(DarkTheme.DANGER);
                status.setText(MusicException.describe(exception));
            }
        });
        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        var cancel = UiStyle.button("取消");
        cancel.addActionListener(event -> dispose());
        var download = UiStyle.primaryButton("开始下载", UiIcons.download());
        download.setName("batch.start");
        var differences = UiStyle.button("检查已下载");
        differences.setName("batch.differences");
        differences.addActionListener(event -> {
            download.putClientProperty("showDifferences", true);
            download.doClick();
        });
        download.addActionListener(event -> {
            final ProcessingOptions options;
            final Path directory;
            final Map<Long, TrackMetadata> metadata;
            try {
                options = processing.options();
                directory = processing.directory();
                metadata = processing.items().stream().collect(Collectors.toUnmodifiableMap(
                        item -> item.metadata().songId(), ProcessingOptionsPanel.PreviewItem::metadata, (first, second) -> first));
            } catch (RuntimeException exception) {
                status.setForeground(DarkTheme.DANGER);
                status.setText(exception.getMessage());
                return;
            }
            var selectedQuality = (AudioQuality) quality.getSelectedItem();
            boolean alwaysCompare = Boolean.TRUE.equals(download.getClientProperty("showDifferences"));
            download.putClientProperty("showDifferences", false);
            download.setEnabled(false);
            differences.setEnabled(false);
            subscribe.setEnabled(false);
            status.setForeground(DarkTheme.MUTED);
            status.setText("正在检查已有文件和保存目录…");
            processing.setBusy(true);
            quality.setEnabled(false);
            fallback.setEnabled(false);
            updateFloor.run();
            worker = new SwingWorker<DownloadManager.Comparison, Void>() {
                @Override protected DownloadManager.Comparison doInBackground() throws Exception {
                    OutputPlanner.preflight(directory, 0, options.needsTags() || options.exportCover());
                    return manager.compare(songs, selectedQuality, directory, original, session.account().userId());
                }
                @Override protected void done() {
                    if (!isDisplayable()) return;
                    worker = null;
                    processing.setBusy(false);
                    quality.setEnabled(true);
                    fallback.setEnabled(true);
                    updateFloor.run();
                    differences.setEnabled(true);
                    subscribe.setEnabled(true);
                    try {
                        var comparison = get();
                        List<Song> selectedSongs = songs;
                        Map<Long, AudioResult> existing = Map.of();
                        if (alwaysCompare || !comparison.removed().isEmpty()
                                || comparison.items().stream().anyMatch(item -> item.difference() != DownloadManager.Difference.NEW)) {
                            var dialog = new IncrementalDownloadDialog(BatchDownloadDialog.this, comparison, sizes);
                            dialog.setVisible(true);
                            var choice = dialog.selection();
                            if (choice == null) {
                                download.setEnabled(processing.validation().isBlank());
                                status.setText(" ");
                                return;
                            }
                            selectedSongs = choice.songs();
                            existing = choice.existing();
                        }
                        store.setProcessing(false, options);
                        store.setDirectory(AppSettingsStore.Directory.DOWNLOAD_OUTPUT, directory);
                        var floor = new DownloadManager.QualityFloor((AudioQuality) minimum.getSelectedItem(), action.getSelectedIndex() == 1);
                        store.setQualityFallback(fallback.isSelected(), floor.minimum(), floor.failBelow());
                        onDownload.accept(new Selection(selectedQuality, new DownloadManager.Destination(directory,
                                options.layout() == ProcessingOptions.Layout.PLAYLIST, directory), options, metadata, preparation,
                                selectedSongs, existing, fallback.isSelected(), floor, sizes.sizes()));
                        dispose();
                    } catch (Exception exception) {
                        status.setForeground(DarkTheme.DANGER);
                        status.setText(MusicException.describe(exception));
                        download.setEnabled(processing.validation().isBlank());
                    }
                }
            };
            worker.execute();
        });
        processing.addChangeListener(() -> download.setEnabled(worker == null && processing.validation().isBlank()));
        processing.setPreparationService(preparation);
        actions.add(subscribe);
        actions.add(differences);
        actions.add(cancel);
        actions.add(download);
        footer.add(actions, BorderLayout.SOUTH);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().setDefaultButton(download);
        getRootPane().registerKeyboardAction(event -> dispose(),
                KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        setMinimumSize(new Dimension(540, 480));
        var available = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(640, available.width - 40), Math.min(680, available.height - 60));
        setLocationRelativeTo(owner);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) {
                sizes.close();
                processing.close();
                if (worker != null) worker.cancel(true);
            }
        });
    }
}
