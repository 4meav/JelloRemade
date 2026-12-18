package com.mentalfrostbyte.jello.atlas.data.store;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The Atlas map's disk threads: two low-priority readers with a priority queue (what is on screen first) and one writer.
 * Nothing else in the Atlas touches region files, so the game and render threads never wait on the disk.
 */
public final class IoScheduler {
    /** Read priorities, soonest first. */
    public enum Priority {
        /** On screen now. */
        VISIBLE,
        /** Near the player: sampling, routes. */
        NEAR,
        /** A worker asked and waits. */
        NORMAL,
        /** Opening a world, reading ahead. */
        PREFETCH
    }

    private static final AtomicLong SEQUENCE = new AtomicLong();

    private static final class IoThread extends Thread {
        final boolean writer;

        IoThread(Runnable task, String name, boolean writer) {
            super(task, name);
            this.writer = writer;
            this.setDaemon(true);
            this.setPriority(Thread.NORM_PRIORITY - 2);
        }
    }

    private record Job(int priority, long sequence, Runnable task) implements Runnable, Comparable<Job> {
        @Override
        public void run() {
            this.task.run();
        }

        @Override
        public int compareTo(Job other) {
            int byPriority = Integer.compare(this.priority, other.priority);
            return byPriority != 0 ? byPriority : Long.compare(this.sequence, other.sequence);
        }
    }

    private static final ThreadPoolExecutor READ = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS,
            new PriorityBlockingQueue<>(), r -> new IoThread(r, "atlas-read", false));
    private static final ExecutorService WRITE = Executors.newSingleThreadExecutor(r -> new IoThread(r, "atlas-write", true));

    private IoScheduler() {
    }

    /** Runs {@code task} on a read thread; lower priorities run after every higher one already queued. */
    public static void read(Priority priority, Runnable task) {
        READ.execute(new Job(priority.ordinal(), SEQUENCE.incrementAndGet(), task));
    }

    /** Runs {@code task} on the writer thread, in order. */
    public static void write(Runnable task) {
        WRITE.execute(task);
    }

    public static boolean onReadThread() {
        return Thread.currentThread() instanceof IoThread t && !t.writer;
    }

    public static boolean onWriteThread() {
        return Thread.currentThread() instanceof IoThread t && t.writer;
    }

    /** Waits until everything queued on the writer so far is done; false when it took longer than {@code timeout}. */
    public static boolean awaitWrites(long timeout, TimeUnit unit) {
        if (onWriteThread()) {
            return true;
        }
        try {
            WRITE.submit(() -> { }).get(timeout, unit);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /** Waits until the read queue is empty and both readers are idle, for tests and the benchmark. */
    public static boolean awaitReads(long timeout, TimeUnit unit) {
        long end = System.nanoTime() + unit.toNanos(timeout);
        while (READ.getQueue().size() + READ.getActiveCount() > 0) {
            if (System.nanoTime() > end) {
                return false;
            }
            try {
                Thread.sleep(1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }
}
