package com.ncmbreaker.audio;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.ncmbreaker.NcmDecoder;
import org.jaudiotagger.audio.AudioHeader;
import org.jaudiotagger.tag.Tag;
import org.jaudiotagger.tag.TagField;
import org.jaudiotagger.tag.TagTextField;
import org.jaudiotagger.tag.flac.FlacTag;
import org.jaudiotagger.tag.id3.AbstractID3v2Frame;
import org.jaudiotagger.tag.id3.AbstractID3v2Tag;
import org.jaudiotagger.tag.id3.ID3v22Tag;
import org.jaudiotagger.tag.id3.framebody.FrameBodyCOMM;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.List;

final class NeteaseTag {
    private static final List<String> FLAC_FIELDS = List.of("DESCRIPTION", "COMMENT");

    private NeteaseTag() { }

    static boolean supported(String format) {
        return "mp3".equals(format) || "flac".equals(format);
    }

    private static String encode(TrackMetadata track, String format, AudioHeader header) throws GeneralSecurityException {
        var data = track.netease();
        var artists = new JsonArray();
        for (var name : track.artists()) {
            var pair = new JsonArray();
            pair.add(name);
            pair.add(data == null ? 0L : data.artistIds().getOrDefault(name, 0L));
            artists.add(pair);
        }
        var aliases = new JsonArray();
        var translations = new JsonArray();
        if (data != null) {
            data.aliases().forEach(aliases::add);
            data.translations().forEach(translations::add);
        }
        var json = new JsonObject();
        json.addProperty("musicId", track.songId());
        json.addProperty("musicName", track.title());
        json.add("artist", artists);
        json.addProperty("albumId", track.albumId());
        json.addProperty("album", track.album());
        json.addProperty("albumPicDocId", data == null ? "" : data.pictureId());
        json.addProperty("albumPic", track.coverUrl());
        json.addProperty("bitrate", Math.max(0, header.getBitRateAsNumber()) * 1000);
        json.addProperty("mp3DocId", data == null ? "" : data.audioId());
        json.addProperty("duration", track.durationMillis() > 0 ? track.durationMillis()
                : Math.max(0, Math.round(header.getPreciseTrackLength() * 1000)));
        json.addProperty("mvId", data == null ? 0 : data.mvId());
        json.add("alias", aliases);
        json.add("transNames", translations);
        json.addProperty("format", format);
        return NcmDecoder.encodeTag(json.toString());
    }

    private static String commentId(AbstractID3v2Tag tag) {
        return tag instanceof ID3v22Tag ? "COM" : "COMM";
    }

    private static String text(TagField field) {
        if (field instanceof AbstractID3v2Frame frame && frame.getBody() instanceof FrameBodyCOMM body)
            return body.getTextWithoutTrailingNulls();
        if (field instanceof TagTextField value) return value.getContent();
        return "";
    }

    private static List<TagField> comments(Tag tag) {
        if (tag instanceof AbstractID3v2Tag id3) return id3.getFields(commentId(id3));
        if (tag instanceof FlacTag flac)
            return FLAC_FIELDS.stream().flatMap(key -> flac.getFields(key).stream()).toList();
        return List.of();
    }

    record Link(TrackMetadata track, String encoded, String problem) {
        boolean missing() { return track == null && problem.isEmpty(); }
    }

    static Link read(Tag tag) {
        TrackMetadata track = null;
        String encoded = "";
        for (var field : comments(tag)) {
            var value = text(field);
            if (!value.startsWith(NcmDecoder.TAG_PREFIX) || value.equals(encoded)) continue;
            try {
                var decoded = TrackMetadata.fromNcm(NcmDecoder.decodeTag(value.getBytes(StandardCharsets.US_ASCII)));
                if (decoded.songId() <= 0) return new Link(null, "", "已有网易云关联缺少歌曲 ID");
                if (track != null && track.songId() != decoded.songId())
                    return new Link(null, "", "文件内的网易云歌曲 ID 不一致");
                track = decoded;
                encoded = value;
            } catch (Exception e) {
                return new Link(null, "", "无法识别已有的网易云关联信息");
            }
        }
        return new Link(track, encoded, "");
    }

    private static boolean linked(TagField field) {
        return text(field).startsWith(NcmDecoder.TAG_PREFIX);
    }

    static boolean write(Tag tag, String value) throws Exception {
        if (tag instanceof AbstractID3v2Tag id3) {
            // PC 客户端使用最后一条注释，保留其余注释的内容和相对顺序。
            var id = commentId(id3);
            var frames = new ArrayList<>(id3.getFields(id));
            if (!frames.isEmpty() && linked(frames.get(frames.size() - 1))) return false;
            var existing = frames.stream().filter(f -> value.equals(text(f))).findFirst().orElse(null);
            if (existing == null) {
                var frame = id3.createFrame(id);
                var body = (FrameBodyCOMM) frame.getBody();
                body.setLanguage("eng");
                body.setDescription("");
                body.setText(value);
                frames.add(frame);
            } else {
                frames.remove(existing);
                frames.add(existing);
            }
            id3.setFrame(id, frames);
            return true;
        }
        if (tag instanceof FlacTag flac) {
            boolean changed = false;
            for (var key : FLAC_FIELDS) {
                if (flac.getFields(key).stream().noneMatch(NeteaseTag::linked)) {
                    flac.addField(key, value);
                    changed = true;
                }
            }
            return changed;
        }
        throw new IOException("无法写入此音频的网易云关联信息");
    }

    static String prepare(Link link, TrackMetadata track, String format, AudioHeader header) throws Exception {
        if (!link.problem().isEmpty()) throw new IOException(link.problem());
        if (!link.missing()) {
            if (track.songId() > 0 && link.track().songId() != track.songId())
                throw new IOException("已有网易云关联与当前歌曲 ID 不一致");
            return link.encoded();
        }
        if (track.songId() <= 0) throw new IOException("缺少网易云歌曲 ID");
        return encode(track, format, header);
    }

    static List<String> notes(Tag tag) {
        return comments(tag).stream().filter(f -> !linked(f)).map(NeteaseTag::text).toList();
    }

    static void verify(Tag tag, String value, List<String> notes) throws IOException {
        if (!notes.equals(notes(tag))) throw new IOException("原有备注校验失败");
        if (tag instanceof AbstractID3v2Tag id3) {
            var fields = id3.getFields(commentId(id3));
            if (!fields.isEmpty() && value.equals(text(fields.get(fields.size() - 1)))) return;
        } else if (tag instanceof FlacTag flac && FLAC_FIELDS.stream().allMatch(key ->
                flac.getFields(key).stream().anyMatch(field -> value.equals(text(field))))) return;
        throw new IOException("网易云关联信息回读校验失败");
    }
}
