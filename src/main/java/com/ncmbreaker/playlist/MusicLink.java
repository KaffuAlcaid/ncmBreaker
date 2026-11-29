package com.ncmbreaker.playlist;

import com.ncmbreaker.netease.music.MusicException;
import com.ncmbreaker.netease.music.MusicModels.SearchType;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Pattern;

public record MusicLink(long id, SearchType type) {
    private static final Pattern EMBEDDED_URL = Pattern.compile(
            "(?i)(?:https?://)?(?:(?:y\\.)?music\\.163\\.com/[^\\s\\u00A0<>\"'()（）【】《》]+|163cn\\.tv/[A-Za-z0-9_-]+)"
    );
    private static final Pattern SHORT_LINK = Pattern.compile(
            "(?i)^https?://163cn\\.tv/[A-Za-z0-9_-]+/?$"
    );
    private static final HttpClient SHORT_HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public boolean song() { return type == SearchType.SONG; }

    public static boolean looksLikeLinkInput(String raw) {
        if (raw == null) return false;
        var text = raw.replace('\u00A0', ' ').strip();
        if (text.matches("#[1-9][0-9]*")) return true;
        return EMBEDDED_URL.matcher(text).find();
    }

    public static MusicLink parse(String input) throws MusicException {
        return parse(input, SearchType.PLAYLIST);
    }

    public static MusicLink parse(String input, boolean songId) throws MusicException {
        return parse(input, songId ? SearchType.SONG : SearchType.PLAYLIST);
    }

    public static MusicLink parse(String input, SearchType defaultType) throws MusicException {
        var cleaned = cleanInput(input);
        if (cleaned.matches("#?[1-9][0-9]{0,18}")) {
            var digits = cleaned.startsWith("#") ? cleaned.substring(1) : cleaned;
            try {
                return new MusicLink(Long.parseLong(digits), defaultType);
            } catch (NumberFormatException ignored) {
            }
        }
        var extracted = extractCandidateUrl(cleaned);
        if (extracted != null && !SHORT_LINK.matcher(extracted).matches()) {
            var parsed = parseNeteaseUrl(extracted);
            if (parsed != null) return parsed;
        }
        throw new MusicException("请输入网易云" + defaultType + "链接、分享口令或 ID");
    }

    public static MusicLink resolve(String input, SearchType defaultType) throws IOException, InterruptedException {
        var cleaned = cleanInput(input);
        var extracted = extractCandidateUrl(cleaned);
        if (extracted != null && SHORT_LINK.matcher(extracted).matches()) {
            var target = resolveShortUrl(extracted);
            var parsed = parseNeteaseUrl(target);
            if (parsed != null) return parsed;
            throw new MusicException("短链接未能解析出有效的歌曲、歌单、专辑或歌手");
        }
        return parse(cleaned, defaultType);
    }

    private static String cleanInput(String raw) {
        if (raw == null) return "";
        return raw.replace('\u00A0', ' ').replace("\\&", "&").strip();
    }

    static String extractCandidateUrl(String text) {
        var matcher = EMBEDDED_URL.matcher(text);
        if (!matcher.find()) return null;
        var candidate = matcher.group();
        while (!candidate.isEmpty() && ",.;!?)，。；！？）》】".indexOf(candidate.charAt(candidate.length() - 1)) >= 0) {
            // Preserve trailing '=' when part of Base64 query parameters such as uct2=...=
            candidate = candidate.substring(0, candidate.length() - 1);
        }
        if (!candidate.regionMatches(true, 0, "http://", 0, 7)
                && !candidate.regionMatches(true, 0, "https://", 0, 8)) {
            candidate = "https://" + candidate;
        }
        return candidate;
    }

    private static String resolveShortUrl(String shortUrl) throws IOException, InterruptedException {
        URI uri;
        try {
            uri = URI.create(shortUrl);
        } catch (IllegalArgumentException exception) {
            throw new MusicException("短链接格式无效");
        }
        if ("http".equalsIgnoreCase(uri.getScheme())) {
            uri = URI.create("https:" + shortUrl.substring(5));
        }
        var request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(6))
                .header("User-Agent", "Mozilla/5.0")
                .GET()
                .build();
        HttpResponse<Void> response;
        try {
            response = SHORT_HTTP.send(request, HttpResponse.BodyHandlers.discarding());
        } catch (IOException exception) {
            throw new MusicException(MusicException.Kind.NETWORK, "短链接解析失败，请检查网络连接后重试");
        }
        int status = response.statusCode();
        if (status < 300 || status >= 400) {
            throw new MusicException("短链接已失效或无法跳转（HTTP " + status + "）");
        }
        var location = response.headers().firstValue("Location")
                .orElseThrow(() -> new MusicException("短链接未返回跳转目标"));
        var resolved = uri.resolve(location.strip());
        var host = resolved.getHost() == null ? "" : resolved.getHost().toLowerCase(Locale.ROOT);
        if (!isNeteaseMusicHost(host)) {
            throw new MusicException("短链接跳转目标不是网易云音乐页面");
        }
        return resolved.toString();
    }

    private static MusicLink parseNeteaseUrl(String rawUrl) {
        String withoutScheme;
        if (rawUrl.regionMatches(true, 0, "https://", 0, 8)) {
            withoutScheme = rawUrl.substring(8);
        } else if (rawUrl.regionMatches(true, 0, "http://", 0, 7)) {
            withoutScheme = rawUrl.substring(7);
        } else {
            return null;
        }

        int slash = withoutScheme.indexOf('/');
        if (slash < 0) return null;
        var hostPort = withoutScheme.substring(0, slash).toLowerCase(Locale.ROOT);
        int colon = hostPort.indexOf(':');
        var host = colon < 0 ? hostPort : hostPort.substring(0, colon);
        if (!isNeteaseMusicHost(host)) return null;

        var remainder = withoutScheme.substring(slash);
        int hash = remainder.indexOf('#');
        String route = remainder;
        if (hash >= 0) {
            var fragment = remainder.substring(hash + 1);
            if (fragment.startsWith("/")) {
                route = fragment;
            } else {
                route = remainder.substring(0, hash);
            }
        }

        int q = route.indexOf('?');
        var path = (q < 0 ? route : route.substring(0, q)).strip();
        var query = q < 0 ? "" : route.substring(q + 1);

        if (path.startsWith("/m/")) {
            path = path.substring(2);
        }
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }

        var type = switch (path.toLowerCase(Locale.ROOT)) {
            case "/song" -> SearchType.SONG;
            case "/playlist", "/discover/toplist", "/toplist" -> SearchType.PLAYLIST;
            case "/album" -> SearchType.ALBUM;
            case "/artist" -> SearchType.ARTIST;
            default -> null;
        };
        if (type == null) return null;

        for (var part : query.split("&")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            var key = part.substring(0, eq).strip();
            if (!"id".equals(key)) continue;
            var rawValue = URLDecoder.decode(part.substring(eq + 1).strip(), StandardCharsets.UTF_8);
            // Strip any accidental trailing text attached to the id token while ignoring uct2/userid/dlt params
            var digitsMatcher = Pattern.compile("^([1-9][0-9]{0,18})").matcher(rawValue);
            if (digitsMatcher.find()) {
                try {
                    long id = Long.parseLong(digitsMatcher.group(1));
                    if (id > 0) return new MusicLink(id, type);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return null;
    }

    private static boolean isNeteaseMusicHost(String host) {
        return "music.163.com".equalsIgnoreCase(host) || "y.music.163.com".equalsIgnoreCase(host);
    }
}
