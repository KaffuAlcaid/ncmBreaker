package com.ncmbreaker.ui.music;

import com.ncmbreaker.app.FileSize;
import com.ncmbreaker.download.DownloadManager.State;
import com.ncmbreaker.download.DownloadManager.Task;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

final class DownloadStats {
    private record Sample(long time, long bytes) { }

    private static final class Rate {
        final ArrayDeque<Sample> samples = new ArrayDeque<>();
        long speed;

        void add(long now, long bytes) {
            if (!samples.isEmpty() && bytes < samples.getLast().bytes()) samples.clear();
            while (!samples.isEmpty() && now - samples.getFirst().time() > TimeUnit.MILLISECONDS.toNanos(3250)) {
                samples.removeFirst();
            }
            samples.addLast(new Sample(now, bytes));
            var first = samples.getFirst();
            speed = first.time() == now ? 0 : (long) ((bytes - first.bytes()) * 1e9 / (now - first.time()));
        }
    }

    private final Map<Task, Rate> rates = new HashMap<>();
    private final Rate overall = new Rate();
    private final ArrayDeque<Sample> history = new ArrayDeque<>();
    private long peak;
    private long activeNanos;
    private long previousTime;
    private long transferred;

    void resume() {
        previousTime = 0;
        history.clear();
    }

    void sample(long now, long bytes, List<Task> tasks) {
        boolean running = tasks.stream().anyMatch(task -> task.started);
        if (previousTime != 0 && (running || bytes != transferred)) activeNanos += now - previousTime;
        previousTime = now;
        transferred = bytes;
        overall.add(now, bytes);
        peak = Math.max(peak, overall.speed);
        history.addLast(new Sample(now, overall.speed));
        while (now - history.getFirst().time() > TimeUnit.SECONDS.toNanos(30)) history.removeFirst();
        rates.keySet().removeIf(task -> !task.started);
        for (var task : tasks) if (task.started) {
            rates.computeIfAbsent(task, t -> new Rate()).add(now, task.receivedBytes);
        }
    }

    long speed(Task task) {
        var rate = rates.get(task);
        return task.started && rate != null && task.receivedBytes < task.totalBytes ? rate.speed : 0;
    }

    long speed() { return overall.speed; }
    long[] history() { return history.stream().mapToLong(Sample::bytes).toArray(); }

    String tooltip() {
        long average = activeNanos > 0 ? (long) (transferred * 1e9 / activeNanos) : 0;
        return "最近 30 秒  ·  本次平均 " + FileSize.format(average) + "/s  ·  峰值 "
                + FileSize.format(peak) + "/s  ·  本次累计 " + FileSize.format(transferred);
    }

    static String progress(List<Task> tasks, long speed, boolean paused, boolean withBytes) {
        long received = 0, remaining = 0;
        int unknown = 0;
        for (var task : tasks) {
            if (task.finished()) {
                if (task.state == State.SUCCEEDED) received += task.receivedBytes;
                continue;
            }
            if (task.state == State.PAUSED) paused = true;
            long size = task.totalBytes;
            long done = task.receivedBytes;
            received += done;
            if (size > 0) remaining += Math.max(0, size - done);
            else unknown++;
        }
        String label = withBytes ? "本次已下载 " + FileSize.format(received) : "";
        if (unknown > 0) return withBytes ? label + "  ·  " + unknown + " 首大小未知" : "";
        if (withBytes && remaining > 0) label += " / " + FileSize.format(received + remaining);
        if (paused || remaining == 0 || speed == 0) return label;
        long seconds = (remaining + speed - 1) / speed;
        String time = seconds >= 3600 ? seconds / 3600 + " 小时 " + seconds / 60 % 60 + " 分钟"
                : seconds >= 60 ? seconds / 60 + " 分 " + seconds % 60 + " 秒" : seconds + " 秒";
        return label + (withBytes ? "  ·  " : "") + "预计剩余 " + time;
    }
}
