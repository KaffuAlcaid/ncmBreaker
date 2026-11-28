package com.ncmbreaker.app;

import java.io.IOException;
import java.util.Properties;

public final class AppVersion {
    private static final String FALLBACK = "0.4.1";
    private static final String CURRENT = loadVersion();

    private AppVersion() {
    }

    public static String current() {
        return CURRENT;
    }

    public static String normalize(String version) {
        if (version == null) return "";
        var text = version.strip();
        if (text.startsWith("v") || text.startsWith("V")) {
            text = text.substring(1).strip();
        }
        return text;
    }

    public static boolean isNewer(String currentVersion, String candidateTag) {
        var current = parseNumbers(currentVersion);
        var candidate = parseNumbers(candidateTag);
        if (current == null || candidate == null) return false;

        var normalizedCandidate = normalize(candidateTag);
        int dash = normalizedCandidate.indexOf('-');
        boolean candidatePreRelease = dash > 0;

        int max = Math.max(current.length, candidate.length);
        for (int i = 0; i < max; i++) {
            int c = i < current.length ? current[i] : 0;
            int r = i < candidate.length ? candidate[i] : 0;
            if (r != c) {
                return r > c && !candidatePreRelease;
            }
        }
        return false;
    }

    private static int[] parseNumbers(String raw) {
        var cleaned = normalize(raw);
        if (cleaned.isEmpty()) return null;
        int sep = cleaned.indexOf('-');
        if (sep >= 0) cleaned = cleaned.substring(0, sep);
        sep = cleaned.indexOf('+');
        if (sep >= 0) cleaned = cleaned.substring(0, sep);
        var parts = cleaned.split("\\.");
        if (parts.length == 0 || parts.length > 5) return null;
        var values = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty() || parts[i].length() > 8) return null;
            try {
                values[i] = Integer.parseInt(parts[i]);
                if (values[i] < 0) return null;
            } catch (NumberFormatException exception) {
                return null;
            }
        }
        return values;
    }

    private static String loadVersion() {
        try (var input = AppVersion.class.getResourceAsStream(
                "/META-INF/maven/com.ncmbreaker/ncm-breaker/pom.properties")) {
            if (input != null) {
                var props = new Properties();
                props.load(input);
                var version = normalize(props.getProperty("version"));
                if (!version.isEmpty()) return version;
            }
        } catch (IOException | RuntimeException ignored) {
        }
        var pkg = AppVersion.class.getPackage();
        if (pkg != null && pkg.getImplementationVersion() != null) {
            var impl = normalize(pkg.getImplementationVersion());
            if (!impl.isEmpty()) return impl;
        }
        return FALLBACK;
    }
}
