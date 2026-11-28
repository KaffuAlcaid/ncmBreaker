package com.ncmbreaker.app;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

public final class UpdateChecker {
    public static final URI PROJECT_URI = URI.create("https://github.com/KaffuAlcaid/ncmBreaker");
    public static final URI RELEASES_URI = URI.create("https://github.com/KaffuAlcaid/ncmBreaker/releases");
    private static final URI LATEST_API_URI = URI.create("https://api.github.com/repos/KaffuAlcaid/ncmBreaker/releases/latest");
    private static final int MAX_BYTES = 256 * 1024;

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public record ReleaseInfo(String version, String tagName, URI url, boolean updateAvailable) {
    }

    private UpdateChecker() {
    }

    public static ReleaseInfo checkLatest() throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(LATEST_API_URI)
                .timeout(Duration.ofSeconds(12))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "NCM-Breaker/" + AppVersion.current())
                .GET()
                .build();

        var response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            response.body().close();
            throw new IOException("检查更新失败（HTTP " + status + "）");
        }

        byte[] bytes;
        try (var input = response.body()) {
            bytes = input.readNBytes(MAX_BYTES + 1);
        }
        if (bytes.length > MAX_BYTES) {
            throw new IOException("版本信息响应异常");
        }

        JsonObject json;
        try {
            json = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException exception) {
            throw new IOException("无法解析版本信息", exception);
        }

        if (bool(json, "draft") || bool(json, "prerelease")) {
            return new ReleaseInfo(AppVersion.current(), "v" + AppVersion.current(), RELEASES_URI, false);
        }

        var tag = string(json, "tag_name");
        var latestVersion = AppVersion.normalize(tag);
        if (latestVersion.isEmpty()) {
            throw new IOException("未读取到有效版本号");
        }

        var htmlUrl = safeGithubUri(string(json, "html_url"));
        boolean newer = AppVersion.isNewer(AppVersion.current(), tag);
        return new ReleaseInfo(latestVersion, tag.startsWith("v") || tag.startsWith("V") ? tag : "v" + latestVersion, htmlUrl, newer);
    }

    private static URI safeGithubUri(String raw) {
        if (raw == null || raw.isBlank()) return RELEASES_URI;
        try {
            var uri = URI.create(raw.strip());
            if ("https".equalsIgnoreCase(uri.getScheme())
                    && uri.getHost() != null
                    && uri.getHost().equalsIgnoreCase("github.com")) {
                return uri;
            }
        } catch (IllegalArgumentException ignored) {
        }
        return RELEASES_URI;
    }

    private static String string(JsonObject obj, String key) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString().strip() : "";
    }

    private static boolean bool(JsonObject obj, String key) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() && obj.get(key).getAsBoolean();
    }
}
