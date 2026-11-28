package com.ncmbreaker.app;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class NeteaseDirectoryDetector {
    private static final List<String> PATH_KEYS = List.of(
            "path", "downloadPath", "downloadDir", "musicFolder", "dir", "savePath"
    );

    private NeteaseDirectoryDetector() {
    }

    public static List<Path> detect() {
        var candidates = new LinkedHashSet<Path>();

        // 1. Parse NetEase Cloud Music client configuration files (Windows / Wine / Linux)
        for (var config : configFiles()) {
            if (!Files.isRegularFile(config)) continue;
            try {
                if (Files.size(config) > 2 * 1024 * 1024) continue;
                var content = Files.readString(config, StandardCharsets.UTF_8).strip();
                if (content.startsWith("{")) {
                    extractJsonPaths(JsonParser.parseString(content), candidates);
                } else {
                    extractIniPaths(content, candidates);
                }
            } catch (IOException | RuntimeException ignored) {
            }
        }

        // 2. Fallback to standard NetEase Cloud Music default download locations
        var home = System.getProperty("user.home", "");
        if (!home.isBlank()) {
            addIfDirectory(candidates, Path.of(home, "Music", "CloudMusic"));
            addIfDirectory(candidates, Path.of(home, "My Music", "CloudMusic"));
            addIfDirectory(candidates, Path.of(home, "Downloads", "CloudMusic"));
        }
        var roots = File.listRoots();
        if (roots != null) {
            for (var root : roots) {
                try {
                    addIfDirectory(candidates, root.toPath().resolve("CloudMusic"));
                } catch (RuntimeException ignored) {
                }
            }
        }

        return pruneNested(List.copyOf(candidates));
    }

    private static List<Path> configFiles() {
        var files = new ArrayList<Path>();
        var localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData != null && !localAppData.isBlank()) {
            addConfigCandidates(files, Path.of(localAppData, "NetEase", "CloudMusic", "conf"));
            addConfigCandidates(files, Path.of(localAppData, "Netease", "CloudMusic", "conf"));
        }
        var home = System.getProperty("user.home", "");
        if (!home.isBlank()) {
            addConfigCandidates(files, Path.of(home, "AppData", "Local", "NetEase", "CloudMusic", "conf"));
            addConfigCandidates(files, Path.of(home, ".cache", "netease-cloud-music"));
            addConfigCandidates(files, Path.of(home, ".config", "netease-cloud-music"));
        }
        return files;
    }

    private static void addConfigCandidates(List<Path> target, Path directory) {
        target.add(directory.resolve("setting"));
        target.add(directory.resolve("setting.json"));
        target.add(directory.resolve("setting.ini"));
        target.add(directory.resolve("netease-cloud-music.ini"));
    }

    private static void extractJsonPaths(JsonElement element, Set<Path> target) {
        if (element == null || element.isJsonNull()) return;
        if (element.isJsonObject()) {
            JsonObject obj = element.getAsJsonObject();
            for (var entry : obj.entrySet()) {
                var key = entry.getKey();
                var val = entry.getValue();
                if (val.isJsonPrimitive() && val.getAsJsonPrimitive().isString()) {
                    var lower = key.toLowerCase(Locale.ROOT);
                    if (PATH_KEYS.stream().anyMatch(k -> k.equalsIgnoreCase(key))
                            || lower.contains("download") || lower.contains("music")) {
                        var raw = val.getAsString().strip();
                        if (!raw.toLowerCase(Locale.ROOT).contains("cache") || raw.toLowerCase(Locale.ROOT).contains("cloudmusic")) {
                            addCandidatePath(target, raw);
                        }
                    }
                } else if (val.isJsonObject()) {
                    // Prioritize Download / download sections
                    extractJsonPaths(val, target);
                }
            }
        }
    }

    private static void extractIniPaths(String text, Set<Path> target) {
        for (var line : text.split("\\R")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            var key = line.substring(0, eq).strip().toLowerCase(Locale.ROOT);
            var value = line.substring(eq + 1).strip();
            if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
                value = value.substring(1, value.length() - 1).strip();
            }
            if (key.contains("download") || key.contains("music") || key.equals("path") || key.equals("dir")) {
                addCandidatePath(target, value);
            }
        }
    }

    private static void addCandidatePath(Set<Path> target, String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 512) return;
        try {
            var path = Path.of(raw);
            if (!path.isAbsolute()) return;
            addIfDirectory(target, path);
        } catch (InvalidPathException ignored) {
        }
    }

    private static void addIfDirectory(Set<Path> target, Path path) {
        try {
            var normalized = path.toAbsolutePath().normalize();
            if (Files.isDirectory(normalized)) {
                target.add(normalized);
            }
        } catch (RuntimeException ignored) {
        }
    }

    private static List<Path> pruneNested(List<Path> paths) {
        var result = new ArrayList<Path>();
        for (var candidate : paths) {
            boolean coveredByParent = paths.stream()
                    .anyMatch(other -> !other.equals(candidate) && candidate.startsWith(other));
            if (!coveredByParent) {
                result.add(candidate);
            }
        }
        return List.copyOf(result);
    }
}
