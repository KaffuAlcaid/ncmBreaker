package com.ncmbreaker.audio;

import com.ncmbreaker.NcmFileIO;
import com.ncmbreaker.download.DownloadCancellation;
import com.ncmbreaker.download.DownloadManager;
import com.ncmbreaker.download.DownloadManager.FileRecord;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.tag.FieldKey;
import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.IntConsumer;

public final class LibraryCheck {
    private LibraryCheck() { }

    public enum Issue {
        TAGS("缺少歌曲信息"), COVER("缺少封面"), LYRICS("缺少歌词"), DUPLICATE("文件重复"),
        VERSIONS("多个版本"), UNREADABLE("无法读取"), NETEASE_LINK("缺少网易云关联信息"),
        LINK_CONFLICT("网易云关联异常");
        private final String label;
        Issue(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public static final class Item {
        public final Path path;
        public final long size;
        public final long modified;
        public final String format;
        public final EnumSet<Issue> issues = EnumSet.noneOf(Issue.class);
        public final FileRecord record;
        public String title = "", artist = "", note = "", encoding = "";
        public TrackMetadata metadata;
        private boolean checkLinks;
        public int duplicate;

        private Item(Path path, FileRecord record) throws IOException {
            this.path = path;
            size = Files.size(path);
            modified = Files.getLastModifiedTime(path).toMillis();
            format = path.getFileName().toString().replaceFirst(".*\\.", "").toLowerCase(Locale.ROOT);
            this.record = record;
            if (record != null && DownloadManager.health(record) == DownloadManager.Difference.PRESENT)
                metadata = record.result().metadata();
        }

        public boolean repairable() {
            return metadata != null && !issues.contains(Issue.UNREADABLE)
                    && (issues.contains(Issue.TAGS) || issues.contains(Issue.COVER) || issues.contains(Issue.LYRICS)
                    || issues.contains(Issue.NETEASE_LINK));
        }
    }

    private static void inspect(Item item) {
        try {
            var audio = AudioFileIO.read(item.path.toFile());
            var header = audio.getAudioHeader();
            item.encoding = item.format.toUpperCase(Locale.ROOT) + " · " + header.getBitRate() + " kbps";
            var tag = audio.getTagOrCreateAndSetDefault();
            if (item.checkLinks && NeteaseTag.supported(item.format)) {
                var link = NeteaseTag.read(tag);
                if (link.missing()) {
                    item.issues.add(Issue.NETEASE_LINK);
                } else if (!link.problem().isEmpty()) {
                    item.issues.add(Issue.LINK_CONFLICT);
                    item.note = link.problem();
                } else if (item.metadata == null || item.metadata.songId() == 0) {
                    item.metadata = link.track();
                } else if (item.metadata.songId() != link.track().songId()) {
                    item.issues.add(Issue.LINK_CONFLICT);
                    item.note = "文件与下载记录的歌曲 ID 不一致";
                    item.metadata = null;
                }
            }
            item.title = tag.getFirst(FieldKey.TITLE);
            item.artist = tag.getFirst(FieldKey.ARTIST);
            if (item.title.isBlank() || item.artist.isBlank() || tag.getFirst(FieldKey.ALBUM).isBlank())
                item.issues.add(Issue.TAGS);
            var art = tag.getFirstArtwork();
            if (art == null || art.getBinaryData() == null || CoverArt.extension(art.getBinaryData()).isEmpty())
                item.issues.add(Issue.COVER);
            if (tag.getFirst(FieldKey.LYRICS).isBlank() && !Files.isRegularFile(OutputPlanner.companion(item.path, ".lrc")))
                item.issues.add(Issue.LYRICS);
        } catch (Exception e) {
            item.issues.add(Issue.UNREADABLE);
            item.note = "无法读取音频或标签";
        }
    }

    public static List<Item> scan(Path directory, Map<Path, FileRecord> records, boolean checkLinks, DownloadCancellation cancel,
                                  IntConsumer progress) throws Exception {
        var items = new ArrayList<Item>();
        var sizes = new HashMap<Long, List<Item>>();
        var variants = new HashMap<String, List<Item>>();
        try (var files = Files.walk(directory)) {
            var paths = files.iterator();
            while (paths.hasNext()) {
                cancel.check();
                var path = paths.next();
                String name = path.getFileName().toString();
                if (!name.matches("(?i).+\\.(mp3|flac|m4a|ogg|wav)") || name.startsWith(".ncm-breaker-")
                        || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) continue;
                var item = new Item(path, records.get(path));
                item.checkLinks = checkLinks;
                inspect(item);
                items.add(item);
                sizes.computeIfAbsent(item.size, k -> new ArrayList<>()).add(item);
                String key = item.metadata != null ? "#" + item.metadata.songId()
                        : item.artist.isBlank() || item.title.isBlank() ? null : item.artist + "\n" + item.title;
                if (key != null) variants.computeIfAbsent(key, k -> new ArrayList<>()).add(item);
                if (items.size() % 25 == 0) progress.accept(items.size());
            }
        }
        int group = 0;
        var buffer = new byte[65536];
        for (var matches : sizes.values()) {
            if (matches.size() < 2) continue;
            var hashes = new HashMap<String, List<Item>>();
            for (var item : matches) {
                var md = MessageDigest.getInstance("SHA-256");
                try (var in = Files.newInputStream(item.path)) {
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        cancel.check();
                        md.update(buffer, 0, n);
                    }
                } catch (IOException error) {
                    item.issues.add(Issue.UNREADABLE);
                    continue;
                }
                String hash = HexFormat.of().formatHex(md.digest());
                hashes.computeIfAbsent(hash, k -> new ArrayList<>()).add(item);
            }
            for (var same : hashes.values()) if (same.size() > 1) {
                group++;
                for (var item : same) { item.duplicate = group; item.issues.add(Issue.DUPLICATE); }
            }
        }
        for (var same : variants.values()) if (same.stream().map(i -> i.encoding).distinct().count() > 1)
            same.forEach(item -> item.issues.add(Issue.VERSIONS));
        return items;
    }

    public static Item repair(Item item, Set<Issue> selected, AudioProcessingService service, DownloadManager manager,
                              DownloadCancellation cancel) throws Exception {
        boolean tags = selected.contains(Issue.TAGS) && item.issues.contains(Issue.TAGS);
        boolean cover = selected.contains(Issue.COVER) && item.issues.contains(Issue.COVER);
        boolean lyrics = selected.contains(Issue.LYRICS) && item.issues.contains(Issue.LYRICS);
        boolean link = selected.contains(Issue.NETEASE_LINK) && item.issues.contains(Issue.NETEASE_LINK);
        var options = new ProcessingOptions(tags, cover, tags || cover, false, false, lyrics, false,
                false, false, false, false, ProcessingOptions.Layout.CURRENT, "", NcmFileIO.ConflictPolicy.SKIP,
                ProcessingOptions.SourceCleanup.KEEP, link);
        var prepared = service.prepare(item.metadata, options, cancel);
        var warnings = new ArrayList<>(prepared.warnings());
        cancel.check();
        if (!Files.isRegularFile(item.path, LinkOption.NOFOLLOW_LINKS) || Files.size(item.path) != item.size
                || Files.getLastModifiedTime(item.path).toMillis() != item.modified)
            throw new IOException("文件已变化，请重新检查");
        var metadata = prepared.metadata();
        AudioTagWriter.write(item.path, item.format, metadata, options, prepared.lyrics().content(false, false),
                new byte[0], () -> CoverArt.load(metadata.coverUrl(), cancel), cancel, warnings);
        if (item.record != null && item.record.bytes() == item.size && item.record.modified() == item.modified)
            manager.updated(item.record);
        var updated = new Item(item.path, manager.library().get(item.path));
        updated.checkLinks = item.checkLinks;
        updated.metadata = metadata;
        inspect(updated);
        if (warnings.isEmpty()) updated.note = "已检查并补全";
        else updated.note = String.join("；", warnings.stream().map(AudioResult.Warning::message).toList());
        if (prepared.lyrics().state() == Lyrics.State.INSTRUMENTAL) updated.issues.remove(Issue.LYRICS);
        return updated;
    }
}
