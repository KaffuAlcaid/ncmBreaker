package com.ncmbreaker.audio;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static com.ncmbreaker.audio.TrackMetadata.*;

public record NeteaseInfo(Map<String, Long> artistIds, String pictureId, String audioId, long mvId,
                          List<String> aliases, List<String> translations) {
    public NeteaseInfo {
        artistIds = Map.copyOf(artistIds);
        aliases = List.copyOf(aliases);
        translations = List.copyOf(translations);
    }

    public static NeteaseInfo fromSong(JsonObject song) {
        var album = object(song, "al");
        String picture = text(album, "pic_str");
        if (picture.isBlank()) picture = text(album, "pic");
        return new NeteaseInfo(ids(song.get("ar")), picture, text(song, "mp3DocId"),
                number(song, "mv"), artistNames(song.get("alia")), artistNames(song.get("tns")));
    }

    static NeteaseInfo fromTag(JsonObject tag) {
        return new NeteaseInfo(ids(tag.get("artist")), text(tag, "albumPicDocId"), text(tag, "mp3DocId"),
                number(tag, "mvId"), artistNames(tag.get("alias")), artistNames(tag.get("transNames")));
    }

    private static Map<String, Long> ids(JsonElement artists) {
        var ids = new HashMap<String, Long>();
        if (artists == null || !artists.isJsonArray()) return ids;
        for (var artist : artists.getAsJsonArray()) {
            if (artist.isJsonObject()) {
                var item = artist.getAsJsonObject();
                ids.put(text(item, "name").strip(), number(item, "id"));
            } else if (artist.isJsonArray()) {
                var pair = artist.getAsJsonArray();
                if (pair.size() >= 2 && pair.get(0).isJsonPrimitive() && pair.get(1).isJsonPrimitive()) {
                    try { ids.put(pair.get(0).getAsString().strip(), Long.parseLong(pair.get(1).getAsString())); }
                    catch (NumberFormatException ignored) { }
                }
            }
        }
        return ids;
    }

    NeteaseInfo fillMissing(NeteaseInfo other) {
        if (other == null || equals(other)) return this;
        var ids = new HashMap<>(other.artistIds);
        artistIds.forEach((name, id) -> { if (id > 0) ids.put(name, id); });
        return new NeteaseInfo(ids, pictureId.isBlank() ? other.pictureId : pictureId,
                audioId.isBlank() ? other.audioId : audioId, mvId > 0 ? mvId : other.mvId,
                aliases.isEmpty() ? other.aliases : aliases, translations.isEmpty() ? other.translations : translations);
    }
}
