package com.ncmbreaker.audio;

import com.ncmbreaker.download.AudioDownloader;
import com.ncmbreaker.download.DownloadCancellation;
import com.ncmbreaker.netease.music.MusicException;
import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public final class CoverArt {
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private CoverArt() { }

    public static String extension(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 255) == 255 && (bytes[1] & 255) == 216 && (bytes[2] & 255) == 255) return ".jpg";
        if (bytes.length >= 8 && (bytes[0] & 255) == 137 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') return ".png";
        if (bytes.length >= 6 && bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F') return ".gif";
        if (bytes.length >= 2 && bytes[0] == 'B' && bytes[1] == 'M') return ".bmp";
        if (bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I' && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') return ".webp";
        return "";
    }

    public static byte[] normalizeForEmbed(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return new byte[0];
        var ext = extension(bytes);
        if (".jpg".equals(ext) || ".png".equals(ext)) return bytes;
        if (ext.isEmpty()) return new byte[0];
        try {
            var decoded = ImageIO.read(new ByteArrayInputStream(bytes));
            if (decoded == null) return new byte[0];
            var out = new ByteArrayOutputStream(Math.max(4096, bytes.length));
            if (ImageIO.write(decoded, "png", out)) {
                return out.toByteArray();
            }
        } catch (Exception ignored) {
        }
        return new byte[0];
    }

    private static String stripWebpParams(String rawUrl) {
        var trimmed = rawUrl.strip();
        int q = trimmed.indexOf('?');
        if (q < 0) return trimmed;
        var base = trimmed.substring(0, q);
        var query = trimmed.substring(q + 1);
        var kept = new StringBuilder();
        for (var part : query.split("&")) {
            var lower = part.toLowerCase(Locale.ROOT);
            if (lower.startsWith("webp=") || lower.equals("type=webp")) continue;
            if (!kept.isEmpty()) kept.append('&');
            kept.append(part);
        }
        return kept.isEmpty() ? base : base + "?" + kept;
    }

    public static byte[] load(String url, DownloadCancellation cancellation) throws Exception {
        cancellation.check();
        if (url.isBlank()) return new byte[0];
        var endpoint = AudioDownloader.endpoint(URI.create(stripWebpParams(url)));
        var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(15))
                .header("Accept", "image/jpeg,image/png,*/*;q=0.8")
                .GET().build();
        var future = HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream());
        cancellation.bind(() -> future.cancel(true));
        HttpResponse<java.io.InputStream> response;
        try { response = future.get(20, TimeUnit.SECONDS); }
        catch (Exception exception) { future.cancel(true); throw exception; }
        try (var input = response.body()) {
            cancellation.bind(input);
            if (response.statusCode() != 200) throw new MusicException("专辑封面暂时无法下载");
            var reader = java.util.concurrent.Executors.newSingleThreadExecutor(task -> {
                var thread = new Thread(task, "album-cover"); thread.setDaemon(true); return thread;
            });
            try {
                var data = reader.submit(() -> input.readNBytes(MAX_BYTES + 1));
                byte[] bytes;
                try { bytes = data.get(15, TimeUnit.SECONDS); }
                catch (Exception exception) { data.cancel(true); throw exception; }
                cancellation.check();
                if (bytes.length > MAX_BYTES) throw new MusicException("专辑封面文件过大");
                return bytes;
            } finally { reader.shutdownNow(); }
        }
    }
}
