package com.ncmbreaker.download;

import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;

/** One budget for all the audio streams owned by a download queue. */
final class DownloadBandwidth {
    private final ArrayDeque<Thread> waiting = new ArrayDeque<>();
    private long limit;
    private long updated;
    private double available;

    synchronized long limit() { return limit; }

    synchronized void setLimit(long bytesPerSecond) {
        limit = Math.max(0, bytesPerSecond);
        available = 0;
        updated = System.nanoTime();
        notifyAll();
    }

    synchronized int acquire(int capacity, DownloadCancellation cancellation) throws InterruptedException {
        if (limit == 0) return capacity;
        var thread = Thread.currentThread();
        waiting.addLast(thread);
        try {
            while (limit > 0) {
                cancellation.check();
                if (waiting.peekFirst() != thread) {
                    wait(100);
                    continue;
                }
                long now = System.nanoTime();
                // Keep at most 100 ms of credit and rotate streams every 25 ms or less.
                available = Math.min(Math.max(1, limit / 10.0), available + (now - updated) * (limit / 1e9));
                updated = now;
                int size = (int) Math.min(capacity, Math.max(1, limit / 40));
                if (available >= size) {
                    available -= size;
                    return size;
                }
                TimeUnit.NANOSECONDS.timedWait(this, Math.max(1, (long) ((size - available) * 1e9 / limit)));
            }
            return capacity;
        } finally {
            waiting.remove(thread);
            notifyAll();
        }
    }

    synchronized void refund(int unused) {
        if (limit > 0) {
            available += unused;
            notifyAll();
        }
    }
}
