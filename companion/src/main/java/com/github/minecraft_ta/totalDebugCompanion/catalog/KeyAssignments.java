package com.github.minecraft_ta.totalDebugCompanion.catalog;

import com.github.minecraft_ta.totalDebugCompanion.util.Signal;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * The keys {@code options.txt} assigns, watched: whoever writes the file, the game when a key is rebound in its controls
 * screen, Companion or an editor, the followers hear of it once the assignments differ from those read before. Another
 * option written, such as the volume, tells nobody. The file's folder is watched, so a file replaced by a rename, as the
 * game and Companion write it, is seen; a deleted file assigns nothing.
 *
 * <p>Every read of the file and every change of what it holds runs on one thread, this owner's, in order: after a
 * write settled, after Companion's own write ({@link #readNow()}), for a page that asks ({@link #assignments()}), and
 * on the retries below. So two reads never race over which one the next change is told against (docs/SYSTEMS.md).</p>
 *
 * <p>A file that cannot be read keeps the assignments read before, and is read again after 1, 5 and 30 seconds and at
 * its next change. A folder that cannot be watched, as before the game first ran or after it was removed, is tried
 * again after 1 and 5 seconds and every 30 seconds after, and the file is read each time, so a change is found by those
 * reads until the folder is watched.</p>
 */
public final class KeyAssignments implements AutoCloseable {
    private static final long SETTLE_MILLIS = 300;
    private static final List<Long> RETRY_MILLIS = List.of(1_000L, 5_000L, 30_000L);
    private static final System.Logger LOGGER = System.getLogger(KeyAssignments.class.getName());

    private final Path options;
    private final Signal changed = new Signal();
    /** This owner's thread: every read and every change of the fields below runs on it. */
    private final ScheduledExecutorService owner = Executors.newSingleThreadScheduledExecutor(task -> Thread.ofPlatform()
            .daemon()
            .name("Companion options.txt")
            .unstarted(task));
    /** Null where the system has no file watching at all; the file is then read on the retries alone. */
    private final WatchService watcher;
    /** Whether the game's folder is watched now; read by callers, set on the owner's thread and in the constructor. */
    private volatile boolean watching;
    private ScheduledFuture<?> pending;
    /** Counts writes seen; only a read for the latest may tell, so a retry of an earlier one cannot read a write in parts. */
    private long generation;
    /** The assignments read last, or null before the first read. */
    private volatile Map<String, KeyBindings.Assignment> read;
    /** Whether the last read failed: a page may show that failure, so the next read that succeeds is told. */
    private boolean unreadable;

    /** Watches {@code options}, whose folder, the game's, may not exist yet: it is watched once it does. */
    public KeyAssignments(Path options) {
        this.options = Objects.requireNonNull(options, "options").toAbsolutePath().normalize();
        this.watcher = watchService();
        if (this.watcher != null) Thread.ofPlatform().daemon().name("Companion options.txt watcher").start(this::watch);
        if (this.watcher == null || !register()) registerLater(0);
        this.owner.execute(() -> read(0, this.generation));
    }

    /** Fires on this owner's thread after the assignments changed. */
    public Signal changed() {
        return this.changed;
    }

    /**
     * The keys the file assigns: as last read while its folder is watched; otherwise read now on this owner's thread,
     * which tells the followers where they changed. Blocking where it reads.
     */
    public Map<String, KeyBindings.Assignment> assignments() throws IOException {
        Map<String, KeyBindings.Assignment> held = this.read;
        if (held != null && this.watching) return held;
        try {
            return this.owner.submit(this::readHere).get();
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof IOException unreadable) throw unreadable;
            throw new IOException(failed.getCause());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Stopped while reading " + this.options);
        } catch (RejectedExecutionException closed) {
            throw new IOException("The project closed while reading " + this.options);
        }
    }

    /** Reads the file now rather than once a watch saw it settle, as after Companion wrote it. */
    public void readNow() {
        try {
            this.owner.execute(() -> {
                try {
                    readHere();
                } catch (IOException unreadable) {
                    written();
                }
            });
        } catch (RejectedExecutionException closed) {
            // Closed with the project.
        }
    }

    private static WatchService watchService() {
        try {
            return FileSystems.getDefault().newWatchService();
        } catch (IOException | RuntimeException unavailable) {
            LOGGER.log(System.Logger.Level.WARNING, "Key assignments are read every 30 seconds, not watched: " + unavailable.getMessage());
            return null;
        }
    }

    /** Watches the game's folder; false where it cannot be, as before it exists. */
    private boolean register() {
        if (this.watcher == null) return false;
        try {
            this.options.getParent().register(this.watcher, StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY, StandardWatchEventKinds.ENTRY_DELETE);
            this.watching = true;
            return true;
        } catch (IOException | RuntimeException unwatchable) {
            return false;
        }
    }

    /** Tries to watch the game's folder again after a while, and reads the file then either way. */
    private void registerLater(int attempt) {
        long delay = RETRY_MILLIS.get(Math.min(attempt, RETRY_MILLIS.size() - 1));
        try {
            this.owner.schedule(() -> {
                boolean watchingNow = register();
                read(0, this.generation);
                if (!watchingNow) registerLater(attempt + 1);
            }, delay, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException closed) {
            // Closed with the project.
        }
    }

    private void watch() {
        try {
            while (true) {
                WatchKey key = this.watcher.take();
                boolean ours = false;
                for (WatchEvent<?> event : key.pollEvents()) {
                    // Lost events may have been about the file too.
                    ours |= event.kind() == StandardWatchEventKinds.OVERFLOW
                            || event.context() instanceof Path name && name.equals(this.options.getFileName());
                }
                if (ours) written();
                if (!key.reset()) {
                    // The folder was removed: what the file assigns is read now, and the folder watched again once it is back.
                    this.watching = false;
                    written();
                    registerLater(0);
                }
            }
        } catch (InterruptedException | ClosedWatchServiceException closed) {
            // Closed with the project.
        }
    }

    /** Reads the file on this owner's thread once it has not been written for {@value #SETTLE_MILLIS} ms, as a write can come in parts. */
    private void written() {
        try {
            this.owner.execute(() -> {
                long generation = ++this.generation;
                schedule(() -> read(0, generation), SETTLE_MILLIS);
            });
        } catch (RejectedExecutionException closed) {
            // Closed with the project.
        }
    }

    /** Replaces the read waiting, if any, with {@code read} in {@code millis}. Owner's thread only. */
    private void schedule(Runnable read, long millis) {
        if (this.pending != null) this.pending.cancel(false);
        try {
            this.pending = this.owner.schedule(read, millis, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException closed) {
            // Closed with the project.
        }
    }

    /** Reads the file for write {@code generation}; a newer write makes it tell nothing and try no more. Owner's thread only. */
    private void read(int attempt, long generation) {
        if (generation != this.generation) return;
        try {
            readHere();
        } catch (IOException unreadable) {
            if (attempt < RETRY_MILLIS.size()) schedule(() -> read(attempt + 1, generation), RETRY_MILLIS.get(attempt));
        }
    }

    /** Reads the file, keeps what it assigns and tells the followers where that changed. Owner's thread only. */
    private Map<String, KeyBindings.Assignment> readHere() throws IOException {
        Map<String, KeyBindings.Assignment> now;
        try {
            now = KeyBindings.readOptions(this.options);
        } catch (IOException | RuntimeException failure) {
            this.unreadable = true;
            throw failure instanceof IOException unreadable ? unreadable : new IOException(failure);
        }
        boolean changed = this.unreadable || this.read != null && !this.read.equals(now);
        this.read = now;
        this.unreadable = false;
        if (changed) this.changed.fire();
        return now;
    }

    /** Stops watching. It never fails, so a project's shutdown goes on to its queued writes after it. */
    @Override
    public void close() {
        this.owner.shutdownNow();
        if (this.watcher == null) return;
        try {
            this.watcher.close();
        } catch (IOException failure) {
            LOGGER.log(System.Logger.Level.WARNING, "The watcher of " + this.options + " did not close: " + failure.getMessage());
        }
    }
}
