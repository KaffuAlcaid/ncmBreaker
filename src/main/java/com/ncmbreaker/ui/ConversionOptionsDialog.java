package com.ncmbreaker.ui;

import com.ncmbreaker.DarkTheme;
import com.ncmbreaker.app.FileSize;
import com.ncmbreaker.audio.AudioProcessingService;
import com.ncmbreaker.audio.ProcessingOptions;
import com.ncmbreaker.audio.TrackMetadata;
import com.ncmbreaker.netease.auth.LoginSession;
import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.util.List;

public final class ConversionOptionsDialog extends JDialog {
    public record Selection(Path directory, ProcessingOptions options) { }
    private Selection selection;

    public ConversionOptionsDialog(Window owner, ProcessingOptions initial, Path directory,
                                   List<ProcessingOptionsPanel.PreviewItem> files, LoginSession session, long totalBytes) {
        super(owner, "转换设置", ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        var previewItems = files.isEmpty() ? List.of(sampleItem()) : files;
        var root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(DarkTheme.WINDOW);
        root.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));

        var heading = new JPanel(new BorderLayout(0, 4));
        heading.setOpaque(false);
        var title = new JLabel("本地转换设置");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 16f));
        heading.add(title, BorderLayout.NORTH);
        var subtitle = new JLabel(files.isEmpty()
                ? "设置默认输出目录、音乐标签、歌词与文件命名规则"
                : "当前已选 " + files.size() + " 个文件 · 音频共 " + FileSize.format(totalBytes));
        subtitle.setForeground(DarkTheme.MUTED);
        heading.add(subtitle, BorderLayout.SOUTH);
        root.add(heading, BorderLayout.NORTH);

        boolean signedIn = session != null && session.account() != null;
        var processing = new ProcessingOptionsPanel(initial, directory, previewItems, "本地转换", true, signedIn, true);
        var preparation = new AudioProcessingService(session);

        var scroll = UiStyle.scrollPane(processing);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        root.add(scroll, BorderLayout.CENTER);

        var footer = new JPanel(new BorderLayout(0, 8));
        footer.setOpaque(false);
        var status = new JLabel(" ");
        status.setForeground(DarkTheme.DANGER);
        status.putClientProperty("html.disable", Boolean.TRUE);
        footer.add(status, BorderLayout.NORTH);

        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        var cancel = UiStyle.button("取消");
        cancel.addActionListener(event -> dispose());
        var save = UiStyle.primaryButton("保存设置");
        save.addActionListener(event -> {
            try {
                selection = new Selection(processing.directory(), processing.options());
                dispose();
            } catch (RuntimeException exception) {
                status.setText(exception.getMessage());
            }
        });
        processing.addChangeListener(() -> {
            var problem = processing.validation();
            boolean metadataLoading = "正在补全歌曲资料".equals(problem);
            status.setForeground(metadataLoading ? DarkTheme.MUTED : DarkTheme.DANGER);
            status.setText(problem.isBlank() ? " " : problem);
            save.setEnabled(problem.isBlank() || metadataLoading);
        });
        if (!files.isEmpty() && signedIn) {
            processing.setPreparationService(preparation);
        }

        actions.add(cancel);
        actions.add(save);
        footer.add(actions, BorderLayout.SOUTH);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().setDefaultButton(save);
        getRootPane().registerKeyboardAction(event -> dispose(),
                KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        setMinimumSize(new Dimension(540, 460));
        var available = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(620, available.width - 40), Math.min(650, available.height - 60));
        setLocationRelativeTo(owner);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) { processing.close(); }
        });
    }

    public Selection selection() {
        return selection;
    }

    private static ProcessingOptionsPanel.PreviewItem sampleItem() {
        var meta = new TrackMetadata(10001L, "Aurora Borealis", List.of("John H. Clarke"),
                20001L, "Northern Lights", List.of("John H. Clarke"), 1, 1, "2024", "", 215000L);
        return new ProcessingOptionsPanel.PreviewItem(
                meta,
                Path.of("Music", "John H. Clarke - Aurora Borealis.ncm"),
                Path.of("Music"),
                "flac",
                1
        );
    }
}
