package com.ncmbreaker.audio;

import com.ncmbreaker.download.AudioDownloader;
import com.ncmbreaker.netease.auth.LoginSession;
import com.ncmbreaker.netease.music.MusicException;
import com.ncmbreaker.netease.music.MusicModels.PreviewStream;
import com.ncmbreaker.netease.music.MusicModels.Song;
import com.ncmbreaker.netease.music.MusicService;
import javazoom.jl.player.Player;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Objects;
import java.util.function.Consumer;

public final class AudioPreviewPlayer implements AutoCloseable {
    public enum State { IDLE, LOADING, PLAYING, ERROR }

    public record Snapshot(State state, Song song, long positionMillis, long durationMillis, boolean trial, String message) {
        public static Snapshot idle() {
            return new Snapshot(State.IDLE, null, 0, 0, false, "");
        }

        public int positionSeconds() {
            return (int) Math.max(0, positionMillis / 1000);
        }

        public int durationSeconds() {
            return (int) Math.max(0, durationMillis / 1000);
        }
    }

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private final Consumer<Snapshot> listener;
    private final Timer progressTimer;
    private long generation;
    private Song currentSong;
    private State currentState = State.IDLE;
    private long currentDurationMillis;
    private boolean currentTrial;
    private volatile Player activePlayer;
    private volatile InputStream activeStream;
    private volatile Thread playbackThread;
    private boolean closed;

    public AudioPreviewPlayer(Consumer<Snapshot> listener) {
        this.listener = Objects.requireNonNull(listener);
        this.progressTimer = new Timer(150, event -> tickProgress());
    }

    public synchronized Song playingSong() {
        return currentSong;
    }

    public synchronized State songState(long songId) {
        if (currentSong == null || currentSong.id() != songId || playbackThread == null) {
            return State.IDLE;
        }
        return currentState;
    }

    public synchronized boolean isPlaying(long songId) {
        return songState(songId) != State.IDLE;
    }

    public void toggle(LoginSession session, Song song) {
        if (isPlaying(song.id())) {
            stop();
        } else {
            play(session, song);
        }
    }

    public synchronized void play(LoginSession session, Song song) {
        if (closed || song == null) return;
        stopInternal(false);
        if (session == null || session.account() == null) {
            notify(new Snapshot(State.ERROR, song, 0, 0, false, "请先登录网易云账号后试听"));
            return;
        }
        long currentGen = ++generation;
        currentSong = song;
        currentState = State.LOADING;
        currentDurationMillis = Math.max(0, song.durationMillis());
        currentTrial = false;
        notify(new Snapshot(State.LOADING, song, 0, currentDurationMillis, false, "正在缓冲试听…"));

        var worker = new Thread(() -> runPlayback(currentGen, session, song), "audio-preview");
        worker.setDaemon(true);
        playbackThread = worker;
        worker.start();
    }

    public synchronized void stop() {
        stopInternal(true);
    }

    private synchronized void stopInternal(boolean emitIdle) {
        generation++;
        progressTimer.stop();
        currentSong = null;
        currentState = State.IDLE;
        currentDurationMillis = 0;
        currentTrial = false;
        var player = activePlayer;
        var stream = activeStream;
        var thread = playbackThread;
        activePlayer = null;
        activeStream = null;
        playbackThread = null;
        if (thread != null) thread.interrupt();
        if (player != null) {
            try { player.close(); } catch (RuntimeException ignored) { }
        }
        if (stream != null) {
            try { stream.close(); } catch (IOException ignored) { }
        }
        if (emitIdle && !closed) {
            notify(Snapshot.idle());
        }
    }

    private void runPlayback(long gen, LoginSession session, Song song) {
        InputStream stream = null;
        Player player = null;
        try {
            PreviewStream preview = new MusicService(session).preview(song.id());
            if (isStale(gen)) return;
            stream = openAudioStream(preview.url(), gen);
            if (isStale(gen)) {
                stream.close();
                return;
            }
            player = new Player(new BufferedInputStream(stream, 32 * 1024));
            long resolvedDuration = preview.durationMillis() > 0
                    ? preview.durationMillis()
                    : Math.max(0, song.durationMillis());
            synchronized (this) {
                if (closed || gen != generation) {
                    player.close();
                    stream.close();
                    return;
                }
                activeStream = stream;
                activePlayer = player;
                currentState = State.PLAYING;
                currentDurationMillis = resolvedDuration;
                currentTrial = preview.trial();
                SwingUtilities.invokeLater(progressTimer::start);
            }
            notify(new Snapshot(State.PLAYING, song, 0, resolvedDuration, preview.trial(), ""));
            player.play();
            synchronized (this) {
                if (!closed && gen == generation) {
                    stopInternal(true);
                }
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (Exception exception) {
            synchronized (this) {
                if (!closed && gen == generation) {
                    progressTimer.stop();
                    currentSong = null;
                    currentState = State.IDLE;
                    currentDurationMillis = 0;
                    activePlayer = null;
                    activeStream = null;
                    playbackThread = null;
                    notify(new Snapshot(State.ERROR, song, 0, 0, false, MusicException.describe(exception)));
                }
            }
        } finally {
            if (player != null) {
                try { player.close(); } catch (RuntimeException ignored) { }
            }
            if (stream != null) {
                try { stream.close(); } catch (IOException ignored) { }
            }
        }
    }

    private InputStream openAudioStream(URI initial, long gen) throws Exception {
        URI target = AudioDownloader.endpoint(initial);
        for (int redirects = 0; redirects < 5; redirects++) {
            if (isStale(gen)) throw new InterruptedException();
            var request = HttpRequest.newBuilder(target)
                    .timeout(Duration.ofSeconds(15))
                    .header("Accept-Encoding", "identity")
                    .GET()
                    .build();
            var response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
            int status = response.statusCode();
            if (status >= 300 && status < 400) {
                response.body().close();
                var location = response.headers().firstValue("Location")
                        .orElseThrow(() -> new MusicException("试听地址跳转失败"));
                target = AudioDownloader.endpoint(target.resolve(location));
                continue;
            }
            if (status != 200) {
                response.body().close();
                throw new MusicException("试听音频加载失败（HTTP " + status + "）");
            }
            return response.body();
        }
        throw new MusicException("试听地址跳转次数过多");
    }

    private synchronized boolean isStale(long gen) {
        return closed || gen != generation || Thread.currentThread().isInterrupted();
    }

    private synchronized void tickProgress() {
        var player = activePlayer;
        var song = currentSong;
        if (closed || player == null || song == null) {
            progressTimer.stop();
            return;
        }
        long posMs = Math.max(0L, player.getPosition());
        listener.accept(new Snapshot(State.PLAYING, song, posMs, currentDurationMillis, currentTrial, ""));
    }

    private void notify(Snapshot snapshot) {
        if (SwingUtilities.isEventDispatchThread()) {
            listener.accept(snapshot);
        } else {
            SwingUtilities.invokeLater(() -> {
                if (!closed) listener.accept(snapshot);
            });
        }
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        stopInternal(false);
    }
}
