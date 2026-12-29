package ch.lkm.soorsi;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ch.lkm.soorsi.Copywraith.Entry;
import ch.lkm.soorsi.Copywraith.Status;

/**
 * The copies on the user's Copywraith server. Does nothing until the user connects one.
 * Use it on the main thread. One job at a time talks to the server in the background.
 */
final class Shared {
    private static final long FIRST_RETRY = 30_000, LAST_RETRY = 15 * 60_000;
    /** How often an open list looks for copies from other devices. */
    static final long WATCH = 5_000;

    private record Outgoing(String text, long time) {}
    private record Job(Copywraith server, int round, List<String> deletes, List<Outgoing> copies, boolean list) {}

    private static final class Result {
        final List<String> deleted = new ArrayList<>();
        final List<Outgoing> handled = new ArrayList<>();
        final List<Entry> added = new ArrayList<>();
        List<Entry> entries;
        Status status = Status.OK;
    }

    private final Preferences prefs;
    private final Runnable changed;
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable work = this::work;
    // Copies wait here in memory while the server is out of reach, for an hour like the list itself.
    private final List<Outgoing> outgoing = new ArrayList<>();
    // These wait as long as it takes. A text that the user removed must not come back.
    private final Set<String> deletes = new LinkedHashSet<>();
    // Texts the user removed while they may have been on their way.
    private final Set<String> withdrawn = new HashSet<>();
    // Copies this phone passed on, to find them again when the user removes one. The server
    // hides texts that look like secrets from its list, and those matter most here.
    private final List<Entry> passed = new ArrayList<>();
    private List<Entry> entries = List.of();
    private Copywraith server;
    private Status status = Status.OK;
    private boolean busy, again, watching, listed;
    private long retry, updated;
    // Goes up when everything is forgotten, so that a job from before leaves no trace.
    private volatile int round;

    Shared(Preferences prefs, Runnable changed) {
        this.prefs = prefs;
        this.changed = changed;
        server = prefs.copywraith();
    }

    boolean connected() { return server != null; }

    /** What went wrong last time, or OK. */
    Status status() { return status; }

    /** Whether the server has answered with its list since the user connected it. */
    boolean listed() { return listed; }

    void settingChanged() {
        Copywraith next = prefs.copywraith();
        if (next == null ? server == null : next.equals(server)) return;
        server = next;
        forget();
        work();
    }

    /** Clears everything in memory. */
    void forget() {
        round++;
        outgoing.clear();
        deletes.clear();
        withdrawn.clear();
        passed.clear();
        entries = List.of();
        status = Status.OK;
        listed = false;
        retry = 0;
        main.removeCallbacks(work);
    }

    void stop() {
        server = null;
        forget();
        network.shutdownNow();
    }

    /** The latest texts from all devices. They are forgotten an hour after the server last sent them. */
    List<Entry> entries() {
        if (!entries.isEmpty() && SystemClock.elapsedRealtime() - updated >= Clips.KEEP) {
            entries = List.of();
            listed = false;
        }
        return entries;
    }

    /** Passes on a new copy. */
    void add(String text) {
        if (!connected()) return;
        outgoing.removeIf(copy -> copy.text().equals(text));
        outgoing.add(new Outgoing(text, SystemClock.elapsedRealtime()));
        withdrawn.remove(text);
        retry = 0;
        work();
    }

    /** Deletes a copy from the server too, unless it is starred there. */
    void remove(String text) {
        if (!connected()) return;
        outgoing.removeIf(copy -> copy.text().equals(text));
        if (busy) withdrawn.add(text);
        List<String> found = new ArrayList<>();
        for (Entry entry : passed) if (entry.text().equals(text)) found.add(entry.id());
        for (Entry entry : entries) {
            if (!entry.text().equals(text)) continue;
            // The list is newer. Someone may have starred the text on another device since.
            if (entry.starred()) found.remove(entry.id());
            else found.add(entry.id());
        }
        deletes.addAll(found);
        passed.removeIf(entry -> entry.text().equals(text));
        hideDeleted();
        if (!deletes.isEmpty()) work();
    }

    /** Keeps the list up to date while the user looks at it. */
    void watch(boolean open) {
        if (watching == open) return;
        watching = open;
        if (open) work();
        else if (retry == 0) main.removeCallbacks(work);
    }

    private void hideDeleted() {
        List<Entry> left = new ArrayList<>(entries);
        left.removeIf(entry -> deletes.contains(entry.id()));
        entries = left;
    }

    private void prune() {
        long now = SystemClock.elapsedRealtime();
        outgoing.removeIf(copy -> now - copy.time() >= Clips.KEEP);
        passed.removeIf(entry -> now - entry.time() >= Clips.KEEP);
    }

    private void work() {
        main.removeCallbacks(work);
        if (!connected()) return;
        prune();
        if (busy) {
            again = true;
            return;
        }
        if (!watching && outgoing.isEmpty() && deletes.isEmpty()) return;
        busy = true;
        Job job = new Job(server, round, new ArrayList<>(deletes), new ArrayList<>(outgoing), watching);
        network.execute(() -> {
            Result result = exchange(job);
            main.post(() -> finish(job, result));
        });
    }

    private Result exchange(Job job) {
        Result result = new Result();
        try {
            for (String id : job.deletes()) {
                job.server().delete(id);
                result.deleted.add(id);
            }
            for (Outgoing copy : job.copies()) {
                if (job.round() != round) return result;
                try {
                    result.added.add(job.server().add(copy.text()));
                } catch (Copywraith.Refused e) {
                    if (e.status != Status.REJECTED) throw e;
                }
                result.handled.add(copy);
            }
            if (job.list()) result.entries = job.server().list();
        } catch (IOException e) {
            result.status = Copywraith.status(e);
        }
        return result;
    }

    private void finish(Job job, Result result) {
        busy = false;
        boolean more = again;
        again = false;
        if (job.round() != round) {
            work();
            return;
        }
        result.deleted.forEach(deletes::remove);
        for (Entry entry : result.added) {
            if (entry.starred()) continue;
            if (withdrawn.contains(entry.text())) more |= deletes.add(entry.id());
            else passed.add(entry);
        }
        withdrawn.clear();
        // A text that was copied again meanwhile has a new time and stays in line.
        outgoing.removeAll(result.handled);
        status = result.status;
        if (result.entries != null) {
            entries = result.entries;
            entries.removeIf(entry -> result.deleted.contains(entry.id()));
            // Starred on another device just before the user removed it here.
            for (Entry entry : entries) if (entry.starred()) deletes.remove(entry.id());
            updated = SystemClock.elapsedRealtime();
            listed = true;
        }
        hideDeleted();
        boolean waiting = !outgoing.isEmpty() || !deletes.isEmpty();
        // Only an unreachable server can recover by itself. The rest needs the user.
        retry = waiting && status == Status.UNREACHABLE ? Math.min(Math.max(FIRST_RETRY, 2 * retry), LAST_RETRY) : 0;
        if (more && status == Status.OK) work();
        // The password stays wrong until the user acts, and each check is hard work for the server.
        else if (watching && status != Status.DENIED) main.postDelayed(work, WATCH);
        else if (retry > 0) main.postDelayed(work, retry);
        changed.run();
    }
}
