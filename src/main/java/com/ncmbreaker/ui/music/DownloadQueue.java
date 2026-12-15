package com.ncmbreaker.ui.music;

import com.ncmbreaker.audio.*;
import com.ncmbreaker.app.FileSize;
import com.ncmbreaker.download.DownloadManager;
import com.ncmbreaker.download.DownloadManager.*;
import com.ncmbreaker.netease.auth.LoginSession;
import com.ncmbreaker.netease.music.AudioQuality;
import com.ncmbreaker.netease.music.MusicModels.Song;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import java.util.*;
import java.util.function.Predicate;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

final class DownloadQueue extends AbstractTableModel implements AutoCloseable {
    private static final String[] COLUMNS = {"歌曲", "音质", "来源", "进度", "速度", "状态"};
    final DownloadManager manager;
    final DownloadStats stats = new DownloadStats();
    private record Row(Task task, Batch header) { }
    private List<Task> tasks;
    private List<Task> filtered;
    private List<Row> rows = List.of();
    private boolean grouped;
    private final Set<Batch> expanded = new HashSet<>();
    private Predicate<Task> filter = task -> true;
    private final AtomicBoolean refreshing = new AtomicBoolean();
    private boolean closed;

    DownloadQueue() { this(new DownloadManager()); }
    DownloadQueue(DownloadManager manager) {
        this.manager = manager;
        tasks = manager.tasks();
        refresh();
        manager.setListener(() -> {
            if (!refreshing.compareAndSet(false, true)) return;
            SwingUtilities.invokeLater(() -> {
                refreshing.set(false);
                if (closed) return;
                tasks = manager.tasks();
                refresh();
            });
        });
    }

    boolean add(LoginSession session, Song song, AudioQuality quality, OutputPlanner.Context context, ProcessingOptions options,
                TrackMetadata metadata, AudioProcessingService processing, long bytes) {
        return manager.add(session, song, quality, context, options, metadata, processing, bytes);
    }
    void addBatch(Batch batch, List<Song> songs, AudioQuality quality, Map<Long, Long> sizes) {
        manager.addBatch(batch, songs, quality, sizes);
    }

    private void refresh() {
        filtered = tasks.stream().filter(filter).toList();
        var next = new ArrayList<Row>();
        if (grouped) {
            var groups = new LinkedHashMap<Object, List<Task>>();
            for (var task : filtered) {
                groups.computeIfAbsent(task.batch == null ? task : task.batch, key -> new ArrayList<>()).add(task);
            }
            groups.forEach((key, songs) -> {
                if (key instanceof Batch batch) {
                    next.add(new Row(null, batch));
                    if (!expanded.contains(batch)) return;
                }
                songs.forEach(task -> next.add(new Row(task, null)));
            });
        } else {
            filtered.forEach(task -> next.add(new Row(task, null)));
        }
        boolean same = rows.equals(next);
        rows = next;
        if (same && !rows.isEmpty()) fireTableRowsUpdated(0, rows.size() - 1);
        else fireTableDataChanged();
    }

    void filter(Predicate<Task> value) { filter = value; refresh(); }
    void group(boolean value) { grouped = value; refresh(); }
    boolean grouped() { return grouped; }
    boolean expanded(Batch batch) { return expanded.contains(batch); }
    void toggle(Batch batch) {
        if (!expanded.add(batch)) expanded.remove(batch);
        refresh();
    }
    Batch header(int row) { return rows.get(row).header(); }
    Task task(int row) { return rows.get(row).task(); }
    List<Task> members(int row) {
        return header(row) == null ? List.of(task(row)) : header(row).tasks;
    }
    List<Task> tasks() { return tasks; }
    List<Task> filtered() { return filtered; }
    void setSuccessListener(Runnable listener) { manager.setSuccessListener(() -> SwingUtilities.invokeLater(listener)); }
    void setBatchListener(Consumer<BatchResult> listener) {
        manager.setBatchListener(result -> SwingUtilities.invokeLater(() -> { if (!closed) listener.accept(result); }));
    }
    boolean hasPendingTasks() { return manager.hasPendingTasks(); }
    void clearFinished() { manager.clearFinished(); }
    @Override public void close() { closed = true; manager.close(); }
    @Override public int getRowCount() { return rows.size(); }
    @Override public int getColumnCount() { return COLUMNS.length; }
    @Override public String getColumnName(int column) { return COLUMNS[column]; }
    @Override public Object getValueAt(int row, int column) {
        var batch = header(row);
        if (batch != null) {
            var songs = batch.tasks;
            int count = songs.size();
            return switch (column) {
                case 0 -> batch.source.name();
                case 1 -> songs.get(0).quality.toString();
                case 2 -> "已处理 " + (count - batch.remaining) + " / " + count + " 首";
                case 3 -> (int) (songs.stream().mapToLong(Task::progress).sum() / count);
                case 4 -> rate(songs.stream().mapToLong(stats::speed).sum());
                default -> batchStatus(songs);
            };
        }
        var task = task(row);
        return switch (column) {
            case 0 -> task.song.title();
            case 1 -> (task.actualQuality != null ? task.actualQuality : task.quality).toString();
            case 2 -> task.sourceName();
            case 3 -> task.progress();
            case 4 -> rate(stats.speed(task));
            default -> task.status;
        };
    }

    private static String rate(long bytes) { return bytes > 0 ? FileSize.format(bytes) + "/s" : "—"; }

    private String batchStatus(List<Task> songs) {
        long running = songs.stream().filter(task -> task.started).count();
        long waiting = songs.stream().filter(task -> task.state == State.WAITING || task.state == State.RETRY_WAIT).count();
        long failed = songs.stream().filter(task -> task.state == State.FAILED).count();
        if (running > 0) {
            var eta = DownloadStats.progress(songs, songs.stream().mapToLong(stats::speed).sum(), manager.paused(), false);
            return running + " 首下载中" + (waiting > 0 ? "，" + waiting + " 首等待" : "") + (eta.isEmpty() ? "" : "  ·  " + eta);
        }
        if (waiting > 0) return waiting + " 首等待下载";
        if (songs.stream().anyMatch(task -> task.state == State.PAUSED)) return "已暂停";
        if (failed > 0) return failed + " 首失败";
        if (songs.stream().allMatch(task -> task.state == State.CANCELLED)) return "已取消";
        long skipped = songs.stream().filter(task -> task.state == State.SKIPPED).count();
        if (skipped > 0) return skipped + " 首已跳过";
        if (songs.stream().allMatch(task -> task.state == State.SUCCEEDED)) return "已完成";
        return "已结束";
    }
}
