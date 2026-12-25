package com.ncmbreaker.audio;

import com.ncmbreaker.download.DownloadCancellation;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.tag.FieldKey;
import org.jaudiotagger.tag.Tag;
import org.jaudiotagger.tag.images.ArtworkFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;
import static com.ncmbreaker.audio.AudioResult.WarningCode.*;

public final class AudioTagWriter {
    private static final Set<String> TAGGABLE_FORMATS = Set.of("flac", "mp3", "m4a", "ogg", "wav");

    static {
        AudioFileIO.getDefaultAudioFileIO();
    }

    @FunctionalInterface public interface CoverSource { byte[] load() throws Exception; }
    private AudioTagWriter() { }

    public static byte[] write(Path source, String format, TrackMetadata metadata, ProcessingOptions options,
                               String lyrics, byte[] containerCover, CoverSource coverSource,
                               DownloadCancellation cancellation, List<AudioResult.Warning> warnings) throws Exception {
        boolean link = options.writesNeteaseLink(format);
        if (!link && !options.tags() && !options.cover() && !options.embedLyrics() && !options.exportCover())
            return new byte[0];
        byte[] selectedCover = containerCover;
        if (!TAGGABLE_FORMATS.contains(format)) {
            if (options.needsTags()) warnings.add(new AudioResult.Warning(TAGS, "此格式已保存，标签保持原样"));
            if (options.exportCover()) selectedCover = loadCover(containerCover, coverSource, cancellation, warnings);
            return selectedCover;
        }
        var temporary = Files.createTempFile(source.getParent(), ".ncm-breaker-tags-", "." + format);
        Path coverFile = null;
        try {
            Files.copy(source, temporary, StandardCopyOption.REPLACE_EXISTING);
            cancellation.check();
            var audio = AudioFileIO.read(temporary.toFile());
            var tag = audio.getTagOrCreateAndSetDefault();
            String association = null;
            var notes = link ? NeteaseTag.notes(tag) : List.<String>of();
            if (link) {
                try {
                    association = NeteaseTag.prepare(NeteaseTag.read(tag), metadata, format, audio.getAudioHeader());
                } catch (Exception e) {
                    warnings.add(new AudioResult.Warning(NETEASE_LINK, "未写入网易云关联信息：" + e.getMessage()));
                }
            }
            boolean changed = false;
            if (options.tags()) {
                changed |= set(tag, FieldKey.TITLE, options.replaceExisting(), metadata.title());
                changed |= set(tag, FieldKey.ARTIST, options.replaceExisting(), metadata.artists().toArray(String[]::new));
                changed |= set(tag, FieldKey.ALBUM, options.replaceExisting(), metadata.album());
                changed |= set(tag, FieldKey.ALBUM_ARTIST, options.replaceExisting(), metadata.albumArtists().toArray(String[]::new));
                if (metadata.track() > 0) changed |= set(tag, FieldKey.TRACK, options.replaceExisting(), Integer.toString(metadata.track()));
                if (metadata.disc() > 0) changed |= set(tag, FieldKey.DISC_NO, options.replaceExisting(), Integer.toString(metadata.disc()));
                changed |= set(tag, FieldKey.YEAR, options.replaceExisting(), metadata.year());
            }
            if (options.embedLyrics() && !lyrics.isBlank()) changed |= set(tag, FieldKey.LYRICS, options.replaceExisting(), lyrics);
            if (options.needsCover()) {
                var existing = tag.getFirstArtwork();
                var existingBytes = existing == null || existing.getBinaryData() == null ? new byte[0] : existing.getBinaryData();
                boolean usable = !CoverArt.extension(existingBytes).isEmpty();
                selectedCover = usable && !options.replaceExisting() ? existingBytes
                        : loadCover(containerCover, coverSource, cancellation, warnings);
                if (selectedCover.length == 0 && usable) selectedCover = existingBytes;
                if (options.cover() && selectedCover.length > 0 && (!usable || options.replaceExisting())) {
                    var embedBytes = CoverArt.normalizeForEmbed(selectedCover);
                    if (embedBytes.length == 0) {
                        warnings.add(new AudioResult.Warning(COVER, "封面图片格式暂不支持内嵌，已跳过封面写入"));
                    } else if (!java.util.Arrays.equals(embedBytes, existingBytes)) {
                        coverFile = Files.createTempFile(source.getParent(), ".ncm-breaker-cover-", CoverArt.extension(embedBytes));
                        Files.write(coverFile, embedBytes);
                        var artwork = ArtworkFactory.createArtworkFromFile(coverFile.toFile());
                        artwork.setPictureType(3);
                        tag.deleteArtworkField();
                        tag.setField(artwork);
                        changed = true;
                    }
                }
            }
            if (association != null) changed |= NeteaseTag.write(tag, association);
            cancellation.check();
            if (changed) {
                audio.commit();
                if (association != null) {
                    var savedTag = AudioFileIO.read(temporary.toFile()).getTag();
                    NeteaseTag.verify(savedTag, association, notes);
                }
                cancellation.check();
                Files.move(temporary, source, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (CancellationException exception) { throw exception; }
        catch (Exception exception) {
            cancellation.check();
            warnings.add(new AudioResult.Warning(TAGS, "标签写入失败，已保留完整音频：" + exception.getMessage()));
        } finally {
            Files.deleteIfExists(temporary);
            if (coverFile != null) Files.deleteIfExists(coverFile);
        }
        return selectedCover;
    }

    private static boolean set(Tag tag, FieldKey field, boolean replace, String... values) throws Exception {
        var usable = java.util.Arrays.stream(values).filter(value -> value != null && !value.isBlank()).toArray(String[]::new);
        if (usable.length == 0 || (!replace && !tag.getFirst(field).isBlank())) return false;
        try {
            tag.setField(field, usable);
        } catch (RuntimeException exception) {
            tag.setField(field, String.join(" / ", usable));
        }
        return true;
    }

    private static byte[] loadCover(byte[] embedded, CoverSource source, DownloadCancellation cancellation,
                                    List<AudioResult.Warning> warnings) {
        if (!CoverArt.extension(embedded).isEmpty()) return embedded;
        try {
            var bytes = source.load();
            cancellation.check();
            if (!CoverArt.extension(bytes).isEmpty()) return bytes;
            warnings.add(new AudioResult.Warning(COVER, bytes.length == 0 ? "未取得专辑封面" : "封面图片格式无法识别"));
        } catch (CancellationException exception) { throw exception; }
        catch (Exception exception) {
            cancellation.check();
            warnings.add(new AudioResult.Warning(COVER, "封面获取失败：" + exception.getMessage()));
        }
        return new byte[0];
    }
}
