package com.ncmbreaker.audio;

import com.ncmbreaker.NcmFileIO.ConflictPolicy;
import java.util.Objects;

public record ProcessingOptions(
        boolean tags, boolean cover, boolean enrich, boolean replaceExisting,
        boolean saveLyrics, boolean embedLyrics, boolean translation, boolean romanization,
        boolean exportCover, boolean albumCover, boolean playlist,
        Layout layout, String template, ConflictPolicy conflictPolicy,
        SourceCleanup sourceCleanup, boolean neteaseLink
) {
    public enum Layout {
        CURRENT("保持现状"), SOURCE("保留输入目录结构"), ARTIST_ALBUM("按歌手 / 专辑整理"),
        PLAYLIST("按歌单整理"), SHARED("共享曲库，按歌单生成 M3U8"), CUSTOM("自定义模板");
        private final String label;
        Layout(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public enum SourceCleanup {
        KEEP("保留原 NCM 文件"),
        TRASH("移入系统回收站"),
        DELETE("直接删除原文件");
        private final String label;
        SourceCleanup(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public ProcessingOptions {
        layout = Objects.requireNonNull(layout);
        if (layout == Layout.SHARED) playlist = true;
        template = Objects.requireNonNullElse(template, "{artist}/{album}/{track} - {title}").strip();
        conflictPolicy = Objects.requireNonNull(conflictPolicy);
        sourceCleanup = Objects.requireNonNullElse(sourceCleanup, SourceCleanup.KEEP);
    }

    public ProcessingOptions(
            boolean tags, boolean cover, boolean enrich, boolean replaceExisting,
            boolean saveLyrics, boolean embedLyrics, boolean translation, boolean romanization,
            boolean exportCover, boolean albumCover, boolean playlist,
            Layout layout, String template, ConflictPolicy conflictPolicy
    ) {
        this(tags, cover, enrich, replaceExisting, saveLyrics, embedLyrics, translation, romanization,
                exportCover, albumCover, playlist, layout, template, conflictPolicy, SourceCleanup.KEEP, false);
    }

    public static ProcessingOptions defaults() {
        return new ProcessingOptions(true, true, false, false, false, false, false, false,
                false, false, false, Layout.CURRENT, "{artist}/{album}/{track} - {title}",
                ConflictPolicy.RENAME, SourceCleanup.KEEP, true);
    }

    public boolean needsLyrics() { return saveLyrics || embedLyrics; }
    public boolean needsCover() { return cover || exportCover; }
    public boolean needsTags() { return tags || cover || embedLyrics || neteaseLink; }
    public boolean writesNeteaseLink(String format) { return neteaseLink && NeteaseTag.supported(format); }
    public ProcessingOptions forSync() {
        return new ProcessingOptions(tags, cover, enrich, replaceExisting, saveLyrics, embedLyrics, translation,
                romanization, exportCover, albumCover, true, layout, template, ConflictPolicy.RENAME, SourceCleanup.KEEP, neteaseLink);
    }
    public ProcessingOptions withPlaylist(boolean enabled) {
        return new ProcessingOptions(tags, cover, enrich, replaceExisting, saveLyrics, embedLyrics, translation,
                romanization, exportCover, albumCover, enabled, layout, template, conflictPolicy, sourceCleanup, neteaseLink);
    }
    public ProcessingOptions metadataOnly() {
        return new ProcessingOptions(false, false, true, false, false, false, false, false, false, false, false,
                layout, template, conflictPolicy, SourceCleanup.KEEP, false);
    }
}
