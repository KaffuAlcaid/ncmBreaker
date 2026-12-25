package com.ncmbreaker.netease.music;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.ncmbreaker.netease.auth.LoginSession;
import com.ncmbreaker.netease.http.NeteaseClient;
import com.ncmbreaker.netease.music.MusicModels.*;
import com.ncmbreaker.audio.TrackMetadata;
import com.ncmbreaker.audio.NeteaseInfo;
import com.ncmbreaker.audio.Lyrics;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.IntConsumer;
import static com.ncmbreaker.netease.music.ApiJson.*;

public final class MusicService {
    private final LoginSession session;

    public MusicService(LoginSession session) { this.session = session; }

    public List<String> suggestions(String keywords, SearchType type) throws IOException, InterruptedException {
        if (keywords.isBlank()) return List.of();
        var parameters = new JsonObject(); parameters.addProperty("s", keywords.strip());
        parameters.addProperty("limit", 8);
        var response = post("/api/search/suggest/web", parameters, NeteaseClient.Protocol.WEAPI);
        var result = object(response, "result");
        var values = new java.util.LinkedHashSet<String>();
        var key = switch (type) {
            case SONG -> "songs";
            case ALBUM -> "albums";
            case PLAYLIST -> "playlists";
            case ARTIST -> "artists";
        };
        for (var value : array(result, key)) {
            if (!value.isJsonObject()) continue;
            var item = value.getAsJsonObject(); var name = text(item, "name");
            if (!name.isBlank()) values.add(name);
        }
        if (type == SearchType.SONG) for (var value : array(result, "artists")) {
            if (value.isJsonObject() && !text(value.getAsJsonObject(), "name").isBlank()) values.add(text(value.getAsJsonObject(), "name"));
        }
        return values.stream().limit(8).toList();
    }

    public SearchResult search(String keywords, SearchType type, int offset) throws IOException, InterruptedException {
        var query = keywords.strip();
        if (query.isEmpty()) throw new MusicException("请输入搜索关键词");
        if (offset < 0) throw new IllegalArgumentException("Negative search offset");
        int limit = 30;
        var parameters = new JsonObject();
        parameters.addProperty("s", query);
        parameters.addProperty("type", type.code());
        parameters.addProperty("limit", limit);
        parameters.addProperty("offset", offset);
        parameters.addProperty("total", true);
        var response = post("/api/cloudsearch/pc", parameters, NeteaseClient.Protocol.WEAPI);
        var result = object(response, "result");
        var songs = new ArrayList<Song>();
        var playlists = new ArrayList<PlaylistHit>();
        var albums = new ArrayList<AlbumHit>();
        var artists = new ArrayList<ArtistHit>();
        var key = switch (type) {
            case SONG -> "songs";
            case PLAYLIST -> "playlists";
            case ALBUM -> "albums";
            case ARTIST -> "artists";
        };
        var items = array(result, key);
        for (var value : items) {
            if (!value.isJsonObject()) continue;
            var item = value.getAsJsonObject();
            if (number(item, "id") <= 0) continue;
            switch (type) {
                case SONG -> songs.add(parseSong(item));
                case PLAYLIST -> playlists.add(new PlaylistHit(number(item, "id"), text(item, "name"),
                        text(object(item, "creator"), "nickname"), (int) number(item, "trackCount"), text(item, "coverImgUrl")));
                case ALBUM -> {
                    var albumArtists = new ArrayList<String>();
                    for (var artist : array(item, "artists")) {
                        if (artist.isJsonObject()) albumArtists.add(text(artist.getAsJsonObject(), "name"));
                    }
                    if (albumArtists.isEmpty()) albumArtists.add(text(object(item, "artist"), "name"));
                    albums.add(new AlbumHit(number(item, "id"), text(item, "name"), String.join(" / ", albumArtists),
                            (int) number(item, "size"), text(item, "picUrl")));
                }
                case ARTIST -> {
                    var cover = text(item, "picUrl");
                    if (cover.isBlank()) cover = text(item, "img1v1Url");
                    artists.add(new ArtistHit(number(item, "id"), text(item, "name"),
                            (int) number(item, "albumSize"), (int) number(item, "musicSize"), cover));
                }
            }
        }
        var countKey = switch (type) {
            case SONG -> "songCount";
            case PLAYLIST -> "playlistCount";
            case ALBUM -> "albumCount";
            case ARTIST -> "artistCount";
        };
        int total = result.has(countKey) ? (int) Math.min(Integer.MAX_VALUE, Math.max(0, number(result, countKey))) : -1;
        boolean more = total >= 0 ? (long) offset + items.size() < total : items.size() == limit;
        if (result.has("hasMore")) more = bool(result, "hasMore");
        else if (result.has("more")) more = bool(result, "more");
        return new SearchResult(type, query, offset, limit, total, more && !items.isEmpty(), songs, playlists, albums, artists);
    }

    public List<Playlist> userPlaylists() throws IOException, InterruptedException {
        var account = session.account();
        if (account == null) throw new MusicException("请先登录网易云账号");
        var playlists = new LinkedHashMap<Long, Playlist>();
        for (int offset = 0; ; ) {
            var data = new JsonObject();
            data.addProperty("uid", account.userId());
            data.addProperty("offset", offset);
            data.addProperty("limit", 200);
            data.addProperty("includeVideo", false);
            var response = post("/api/user/playlist", data, NeteaseClient.Protocol.WEAPI);
            var page = array(response, "playlist");
            int before = playlists.size();
            for (var element : page) {
                var item = element.getAsJsonObject();
                boolean own = number(object(item, "creator"), "userId") == account.userId();
                var category = own && number(item, "specialType") == 5 ? Category.LIKED
                        : own ? Category.CREATED : Category.COLLECTED;
                var playlist = new Playlist(number(item, "id"), text(item, "name"),
                        (int) number(item, "trackCount"), text(item, "coverImgUrl"), category);
                if (playlist.id() > 0) playlists.putIfAbsent(playlist.id(), playlist);
            }
            if (!bool(response, "more")) break;
            if (page.isEmpty() || playlists.size() == before) {
                throw new MusicException("歌单分页返回不完整，请刷新重试");
            }
            offset += page.size();
        }
        return List.copyOf(playlists.values());
    }

    public PlaylistContent playlist(long id, IntConsumer progress) throws IOException, InterruptedException {
        var request = new JsonObject();
        request.addProperty("id", id);
        request.addProperty("n", 0);
        request.addProperty("s", 0);
        var response = post("/api/v6/playlist/detail", request, NeteaseClient.Protocol.EAPI);
        var item = object(response, "playlist");
        if (number(item, "id") != id) throw new MusicException("未找到该歌单，或当前账号无法访问");
        var ids = new ArrayList<Long>();
        for (var track : array(item, "trackIds")) {
            long songId = track.isJsonObject() ? number(track.getAsJsonObject(), "id") : track.getAsLong();
            if (songId > 0) ids.add(songId);
        }
        int count = (int) number(item, "trackCount");
        if (ids.isEmpty() && count > 0) throw new MusicException("服务器没有返回歌单中的歌曲，请刷新重试");
        var songs = songs(ids, progress);
        return new PlaylistContent(new Playlist(id, text(item, "name"), count,
                text(item, "coverImgUrl"), Category.CREATED), songs, count);
    }

    public PlaylistContent album(long id) throws IOException, InterruptedException {
        var response = post("/api/v1/album/" + id, new JsonObject(), NeteaseClient.Protocol.WEAPI);
        var album = object(response, "album");
        if (number(album, "id") != id) throw new MusicException("未找到该专辑，或当前账号无法访问");
        var songs = new ArrayList<Song>();
        for (var item : array(response, "songs")) {
            if (item.isJsonObject() && number(item.getAsJsonObject(), "id") > 0) songs.add(parseSong(item.getAsJsonObject()));
        }
        int count = album.has("size") ? (int) number(album, "size") : songs.size();
        if (songs.isEmpty() && count > 0) throw new MusicException("服务器没有返回专辑中的歌曲，请重试");
        return new PlaylistContent(new Playlist(id, text(album, "name"), count, text(album, "picUrl"), Category.CREATED),
                songs, count, CollectionType.ALBUM);
    }

    public ArtistProfile artistProfile(long id) throws IOException, InterruptedException {
        var response = post("/api/v1/artist/" + id, new JsonObject(), NeteaseClient.Protocol.WEAPI);
        var artistObj = object(response, "artist");
        if (number(artistObj, "id") != id) throw new MusicException("未找到该歌手，或当前账号无法访问");
        var cover = text(artistObj, "picUrl");
        if (cover.isBlank()) cover = text(artistObj, "img1v1Url");
        var hit = new ArtistHit(id, text(artistObj, "name"),
                (int) number(artistObj, "albumSize"), (int) number(artistObj, "musicSize"), cover);
        var hotSongs = new ArrayList<Song>();
        for (var item : array(response, "hotSongs")) {
            if (item.isJsonObject() && number(item.getAsJsonObject(), "id") > 0) {
                hotSongs.add(parseSong(item.getAsJsonObject()));
            }
        }
        return new ArtistProfile(hit, hotSongs);
    }

    public SearchResult artistAlbums(long artistId, String artistName, int offset) throws IOException, InterruptedException {
        if (offset < 0) throw new IllegalArgumentException("Negative album offset");
        int limit = 30;
        var params = new JsonObject();
        params.addProperty("offset", offset);
        params.addProperty("limit", limit);
        params.addProperty("total", true);
        var response = post("/api/artist/albums/" + artistId, params, NeteaseClient.Protocol.WEAPI);
        var artistObj = object(response, "artist");
        var resolvedName = artistName == null || artistName.isBlank() ? text(artistObj, "name") : artistName;
        var albums = new ArrayList<AlbumHit>();
        for (var value : array(response, "hotAlbums")) {
            if (!value.isJsonObject()) continue;
            var item = value.getAsJsonObject();
            if (number(item, "id") <= 0) continue;
            var albumArtists = new ArrayList<String>();
            for (var ar : array(item, "artists")) {
                if (ar.isJsonObject()) albumArtists.add(text(ar.getAsJsonObject(), "name"));
            }
            if (albumArtists.isEmpty()) albumArtists.add(text(object(item, "artist"), "name"));
            if (albumArtists.isEmpty() && !resolvedName.isBlank()) albumArtists.add(resolvedName);
            albums.add(new AlbumHit(number(item, "id"), text(item, "name"),
                    String.join(" / ", albumArtists), (int) number(item, "size"), text(item, "picUrl")));
        }
        int total = artistObj.has("albumSize") ? (int) Math.max(0, number(artistObj, "albumSize")) : -1;
        boolean more = bool(response, "more");
        return new SearchResult(SearchType.ALBUM, resolvedName, offset, limit, total, more && !albums.isEmpty(),
                List.of(), List.of(), albums, List.of());
    }

    public PreviewStream preview(long songId) throws IOException, InterruptedException {
        if (session.account() == null) throw new MusicException(MusicException.Kind.AUTHORIZATION, "请先登录网易云账号");
        var request = new JsonObject();
        request.addProperty("ids", "[" + songId + "]");
        request.addProperty("level", "exhigh");
        request.addProperty("encodeType", "mp3");

        JsonObject response = session.client().post("/api/song/enhance/player/url/v1", request, NeteaseClient.Protocol.WEAPI);
        JsonObject data = firstTrackData(response);
        String rawUrl = text(data, "url");

        if (rawUrl.isBlank()) {
            var fallbackReq = new JsonObject();
            fallbackReq.addProperty("ids", "[" + songId + "]");
            fallbackReq.addProperty("br", 128000);
            var fallbackResp = session.client().post("/api/song/enhance/player/url", fallbackReq, NeteaseClient.Protocol.WEAPI);
            if (number(fallbackResp, "code") == 200) {
                response = fallbackResp;
                data = firstTrackData(fallbackResp);
                rawUrl = text(data, "url");
            }
        }

        success(response);
        if (data.isEmpty() || rawUrl.isBlank()) {
            throw new MusicException("当前歌曲暂无可播放的试听音源");
        }
        var audioType = text(data, "type").toLowerCase(java.util.Locale.ROOT);
        if (!audioType.isBlank() && !"mp3".equals(audioType)) {
            throw new MusicException("当前试听流格式（" + audioType.toUpperCase(java.util.Locale.ROOT) + "）暂不支持直接播放");
        }
        var endpoint = com.ncmbreaker.download.AudioDownloader.endpoint(URI.create(rawUrl));
        boolean trial = (data.has("freeTrialInfo") && !data.get("freeTrialInfo").isJsonNull())
                || (data.has("trialInfo") && !data.get("trialInfo").isJsonNull());
        long time = number(data, "time");
        return new PreviewStream(songId, endpoint, time, trial);
    }

    private static JsonObject firstTrackData(JsonObject response) {
        var items = array(response, "data");
        return !items.isEmpty() && items.get(0).isJsonObject() ? items.get(0).getAsJsonObject() : new JsonObject();
    }

    public List<Song> songs(List<Long> ids, IntConsumer progress) throws IOException, InterruptedException {
        var found = new LinkedHashMap<Long, Song>();
        for (int start = 0; start < ids.size(); start += 200) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            var batch = ids.subList(start, Math.min(start + 200, ids.size()));
            var query = new JsonArray();
            for (long id : batch) {
                var entry = new JsonObject();
                entry.addProperty("id", id);
                query.add(entry);
            }
            var data = new JsonObject();
            data.addProperty("c", query.toString());
            var response = post("/api/v3/song/detail", data, NeteaseClient.Protocol.WEAPI);
            for (var value : array(response, "songs")) {
                var song = parseSong(value.getAsJsonObject());
                found.put(song.id(), song);
            }
            progress.accept(Math.min(start + 200, ids.size()));
        }
        return ids.stream().map(id -> found.getOrDefault(id, Song.missing(id))).toList();
    }

    public List<QualityOption> qualities(long songId) throws IOException, InterruptedException {
        var parameters = new JsonObject();
        parameters.addProperty("songId", songId);
        var response = post("/api/song/music/detail/get", parameters, NeteaseClient.Protocol.EAPI);
        var data = object(response, "data");
        var options = qualityOptions(data);
        if (options.isEmpty()) throw new MusicException(MusicException.Kind.QUALITY, "这首歌暂时没有可用的音质信息");
        return options;
    }

    public java.util.Map<Long, List<QualityOption>> qualities(List<Long> ids) throws IOException, InterruptedException {
        var result = new LinkedHashMap<Long, List<QualityOption>>();
        for (int start = 0; start < ids.size(); start += 200) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            var batch = ids.subList(start, Math.min(start + 200, ids.size()));
            var query = new JsonArray();
            for (long id : batch) {
                var item = new JsonObject(); item.addProperty("id", id); query.add(item);
                result.put(id, List.of());
            }
            var request = new JsonObject(); request.addProperty("c", query.toString());
            var response = post("/api/v3/song/detail", request, NeteaseClient.Protocol.WEAPI);
            for (var value : array(response, "songs")) {
                if (!value.isJsonObject()) continue;
                var song = value.getAsJsonObject(); long id = number(song, "id");
                if (result.containsKey(id)) result.put(id, qualityOptions(song));
            }
        }
        return java.util.Map.copyOf(result);
    }

    private static List<QualityOption> qualityOptions(JsonObject data) {
        var options = new ArrayList<QualityOption>();
        for (var quality : AudioQuality.values()) {
            var resource = object(data, quality.resourceKey());
            if (quality == AudioQuality.SKY) {
                for (var alternative : array(data, "sks")) {
                    if (alternative.isJsonObject() && "c51".equals(text(alternative.getAsJsonObject(), "it"))) {
                        resource = alternative.getAsJsonObject();
                        break;
                    }
                }
            }
            if (number(resource, "size") > 0) {
                options.add(new QualityOption(quality, number(resource, "size"),
                        (int) number(resource, "sr"), (int) number(resource, "br")));
            }
        }
        return List.copyOf(options);
    }

    public TrackMetadata songMetadata(long songId) throws IOException, InterruptedException {
        var item = new JsonObject();
        item.addProperty("id", songId);
        var items = new JsonArray();
        items.add(item);
        var request = new JsonObject();
        request.addProperty("c", items.toString());
        var response = post("/api/v3/song/detail", request, NeteaseClient.Protocol.WEAPI);
        for (var value : array(response, "songs")) {
            if (value.isJsonObject() && number(value.getAsJsonObject(), "id") == songId) {
                return TrackMetadata.fromSongJson(value.getAsJsonObject());
            }
        }
        throw new MusicException("未取得对应歌曲的详细资料");
    }

    public java.util.Map<Long, TrackMetadata> songMetadata(List<Long> ids) throws IOException, InterruptedException {
        var result = new LinkedHashMap<Long, TrackMetadata>();
        for (int start = 0; start < ids.size(); start += 200) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            var query = new JsonArray();
            for (long id : ids.subList(start, Math.min(start + 200, ids.size()))) {
                var item = new JsonObject(); item.addProperty("id", id); query.add(item);
            }
            var request = new JsonObject(); request.addProperty("c", query.toString());
            var response = post("/api/v3/song/detail", request, NeteaseClient.Protocol.WEAPI);
            for (var value : array(response, "songs")) {
                if (value.isJsonObject() && number(value.getAsJsonObject(), "id") > 0) {
                    var metadata = TrackMetadata.fromSongJson(value.getAsJsonObject()); result.put(metadata.songId(), metadata);
                }
            }
        }
        return java.util.Map.copyOf(result);
    }

    public java.util.Map<Long, TrackMetadata> albumMetadata(long albumId) throws IOException, InterruptedException {
        var response = post("/api/v1/album/" + albumId, new JsonObject(), NeteaseClient.Protocol.WEAPI);
        var album = object(response, "album");
        if (number(album, "id") != albumId) throw new MusicException("未取得对应专辑的详细资料");
        var artists = TrackMetadata.artistNames(album.get("artists"));
        if (artists.isEmpty()) artists = TrackMetadata.artistNames(album.get("artist"));
        var common = new TrackMetadata(0, "", List.of(), albumId, text(album, "name"), artists,
                0, 0, TrackMetadata.year(album), text(album, "picUrl"), 0);
        var result = new LinkedHashMap<Long, TrackMetadata>();
        result.put(0L, common);
        for (var item : array(response, "songs")) {
            if (item.isJsonObject() && number(item.getAsJsonObject(), "id") > 0) {
                var song = TrackMetadata.fromSongJson(item.getAsJsonObject()).fillMissing(common);
                result.put(song.songId(), song);
            }
        }
        return java.util.Map.copyOf(result);
    }

    public Lyrics lyrics(long songId) throws IOException, InterruptedException {
        var request = new JsonObject();
        request.addProperty("id", songId);
        for (var key : List.of("tv", "lv", "rv", "kv")) request.addProperty(key, -1);
        request.addProperty("_nmclfl", 1);
        var response = post("/api/song/lyric", request, NeteaseClient.Protocol.EAPI);
        var original = text(object(response, "lrc"), "lyric");
        var state = bool(response, "nolyric") ? Lyrics.State.INSTRUMENTAL
                : original.isBlank() ? Lyrics.State.UNAVAILABLE : Lyrics.State.AVAILABLE;
        return new Lyrics(state, original, text(object(response, "tlyric"), "lyric"),
                text(object(response, "romalrc"), "lyric"));
    }

    public AuthorizedDownload authorize(long id, AudioQuality quality) throws IOException, InterruptedException {
        if (session.account() == null) throw new MusicException(MusicException.Kind.AUTHORIZATION, "请先登录网易云账号");
        var request = new JsonObject();
        request.addProperty("id", id);
        request.addProperty("level", quality.level());
        request.addProperty("immerseType", "c51");
        var profile = quality == AudioQuality.VIVID ? NeteaseClient.ClientProfile.AUDIO_VIVID
                : NeteaseClient.ClientProfile.DESKTOP;
        var response = session.client().post("/api/song/enhance/download/url/v1", request,
                NeteaseClient.Protocol.EAPI, profile);
        success(response);
        var data = object(response, "data");
        if (number(data, "id") != id || number(data, "code") != 200 || text(data, "url").isBlank()) {
            throw new MusicException(MusicException.Kind.AUTHORIZATION, "当前账号无法下载这首歌的所选音质");
        }
        for (var key : List.of("freeTrialInfo", "trialInfo")) {
            if (data.has(key) && !data.get(key).isJsonNull()) {
                throw new MusicException(MusicException.Kind.AUTHORIZATION, "服务器只提供试听内容，请选择其他音质或检查账号权限");
            }
        }
        var actual = AudioQuality.fromLevel(text(data, "level"));
        if (actual == null || number(data, "size") <= 0) throw new MusicException("服务器返回的下载信息不完整");
        try {
            return new AuthorizedDownload(id, quality, actual, URI.create(text(data, "url")),
                    number(data, "size"), text(data, "md5"), text(data, "type"));
        } catch (IllegalArgumentException exception) {
            throw new MusicException("服务器返回的下载地址无效");
        }
    }

    private JsonObject post(String path, JsonObject data, NeteaseClient.Protocol protocol) throws IOException, InterruptedException {
        if (session.account() == null) throw new MusicException("请先登录网易云账号");
        var response = session.client().post(path, data, protocol);
        success(response);
        return response;
    }

    private static Song parseSong(JsonObject item) {
        var artists = new ArrayList<String>();
        for (var artist : array(item, "ar")) artists.add(text(artist.getAsJsonObject(), "name"));
        var album = object(item, "al");
        return new Song(number(item, "id"), text(item, "name"), artists,
                text(album, "name"), number(album, "id"), text(album, "picUrl"),
                number(item, "dt"), (int) number(item, "no"), true, NeteaseInfo.fromSong(item));
    }
}
