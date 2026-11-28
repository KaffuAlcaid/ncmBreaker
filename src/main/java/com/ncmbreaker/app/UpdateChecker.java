package com.ncmbreaker.app;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class UpdateChecker {
    private static final String REPOSITORY = "KaffuAlcaid/ncmBreaker";
    public static final URI PROJECT_URI = URI.create("https://github.com/" + REPOSITORY);
    public static final URI RELEASES_URI = URI.create("https://github.com/" + REPOSITORY + "/releases");

    private static final Pattern STABLE_TAG = Pattern.compile("^v?\\d+\\.\\d+\\.\\d+$");
    private static final int MAX_BYTES = 256 * 1024;

    private record MetadataSource(String name, URI uri, String accept, Duration timeout) {
    }

    private static final List<MetadataSource> SOURCES = List.of(
            new MetadataSource(
                    "JSDMirror CDN",
                    URI.create("https://cdn.jsdmirror.com/gh/" + REPOSITORY + "@updates/latest.json"),
                    "application/json",
                    Duration.ofSeconds(6)
            ),
            new MetadataSource(
                    "GitHub",
                    URI.create("https://api.github.com/repos/" + REPOSITORY + "/releases/latest"),
                    "application/vnd.github+json",
                    Duration.ofSeconds(12)
            )
    );

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public record ReleaseInfo(String version, String tagName, URI url, boolean updateAvailable) {
    }

    private UpdateChecker() {
    }

    public static ReleaseInfo checkLatest() throws IOException, InterruptedException {
        var failures = new ArrayList<String>(SOURCES.size());
        for (var source : SOURCES) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException();
            }
            try {
                return fetchFrom(source);
            } catch (InterruptedException exception) {
                throw exception;
            } catch (IOException exception) {
                failures.add(source.name() + "：" + exception.getMessage());
            }
        }
        throw new IOException("无法获取版本信息（请检查网络连接后重试）");
    }

    static ReleaseInfo parseManifest(String rawJson, String currentVersion) throws IOException {
        JsonObject json;
        try {
            json = JsonParser.parseString(rawJson).getAsJsonObject();
        } catch (RuntimeException exception) {
            throw new IOException("无法解析版本信息", exception);
        }

        if (bool(json, "draft") || bool(json, "prerelease")) {
            throw new IOException("未找到可用的正式版本");
        }

        var rawTag = string(json, "tag_name");
        if (!STABLE_TAG.matcher(rawTag).matches()) {
            throw new IOException("未读取到有效的正式版本号");
        }

        var latestVersion = AppVersion.normalize(rawTag);
        var normalizedTag = rawTag.startsWith("v") ? rawTag : "v" + latestVersion;
        // Construct release page URL deterministically so a mirror cannot redirect to an external host.
        var releaseUrl = URI.create("https://github.com/" + REPOSITORY + "/releases/tag/"
                + URLEncoder.encode(normalizedTag, StandardCharsets.UTF_8));
        boolean newer = AppVersion.isNewer(currentVersion, normalizedTag);
        return new ReleaseInfo(latestVersion, normalizedTag, releaseUrl, newer);
    }

    private static ReleaseInfo fetchFrom(MetadataSource source) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(source.uri())
                .timeout(source.timeout())
                .header("Accept", source.accept())
                .header("User-Agent", "NCM-Breaker/" + AppVersion.current())
                .GET()
                .build();

        var response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            response.body().close();
            throw new IOException("HTTP " + status);
        }

        byte[] bytes;
        try (var input = response.body()) {
            bytes = input.readNBytes(MAX_BYTES + 1);
        }
        if (bytes.length > MAX_BYTES) {
            throw new IOException("版本信息响应过大");
        }
        return parseManifest(new String(bytes, StandardCharsets.UTF_8), AppVersion.current());
    }

    private static String string(JsonObject obj, String key) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString().strip() : "";
    }

    private static boolean bool(JsonObject obj, String key) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() && obj.get(key).getAsBoolean();
    }
}
