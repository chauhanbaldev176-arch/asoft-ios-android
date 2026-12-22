package com.asoft.ios;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * The xnuhost processes of this install that a run before left behind, and how they are ended. xnuhost's main process, its
 * factory and its task processes (forks of it) all carry the engine's command line, and every one of them holds the Data
 * store's flock (run/data/xnuhost.lock) until the whole tree is gone: a Start that meets a live one is refused by the engine
 * ("is in use by another xnuhost", exit 2). So the app looks at the whole tree: before a Start, in the panel, and after a Stop.
 *
 * No Android in here: /proc comes in as a folder and the signals and the clock as {@link Host}, so the JVM tests run all of it
 * (HostedLeftoverTest).
 *
 * "Ours" is: the same uid as this app (an app's uid is its own; another app's process is not even listed on a phone that hides
 * other uids' /proc entries, and is skipped here when it is), not a zombie, not this process, and
 *  - a command line that is xnuhost's own (HostedRun.ownCmdline: libxnuhost.so, ABI 1, the overlay or bench mode), or
 *  - a process whose program file (/proc/pid/exe) is libxnuhost.so but whose command line is not (a task that changed its own
 *    title). The self-test the app runs ("libxnuhost.so --selftest") is neither: it has the engine's name and not its arguments.
 */
final class HostedLeftover {
    private HostedLeftover() {}

    /** TERM, then this long for the list to become empty, then KILL, then this long (HostedRun.STOP_GRACE_MS is the first). */
    static final long TERM_WAIT_MS = HostedRun.STOP_GRACE_MS, KILL_WAIT_MS = 15_000, POLL_MS = 200;

    // -- the words the person sees

    /** The panel while a Start ends the xnuhost from before. */
    static final String CLEARING = "iOS 27 was still running from before. Stopping it first…";
    /** The panel's state line, and its card line, while one is there and this app follows no run. */
    static final String STATUS = "Still running";
    static final String PANEL_LINE = "iOS 27 is still running from before.";
    static final String PANEL_DETAILS = "iOS 27 is still running from before: an earlier run of the app left it behind. "
            + "Stop ends it. Start ends it first and then starts iOS 27 again.";
    /** The start did not happen: the one from before cannot be ended (not a crash). */
    static final String STUCK = "iOS 27 did not start: the one from before is still running and could not be ended. "
            + "Restarting the phone ends it.";

    /** A Stop that could not end it. */
    static final String STUCK_STOP = "iOS 27 could not be turned off: it is still running and could not be ended. "
            + "Restarting the phone ends it.";

    // -- one process

    /** One process as /proc shows it. @exe: where /proc/pid/exe points ("" when it cannot be read). */
    static final class Entry {
        final int pid, ppid, uid;
        final char state;
        final String cmdline, exe;

        Entry(int pid, int ppid, int uid, char state, String cmdline, String exe) {
            this.pid = pid;
            this.ppid = ppid;
            this.uid = uid;
            this.state = state;
            this.cmdline = cmdline == null ? "" : cmdline;
            this.exe = exe == null ? "" : exe;
        }

        @Override
        public String toString() {
            return pid + " (parent " + ppid + ")";
        }
    }

    private static String base(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    /** Whether @e is an xnuhost of this install, whoever its owner (see the class comment). */
    static boolean isEngine(Entry e) {
        if (HostedRun.ownCmdline(e.cmdline)) {
            return true;
        }
        String exe = e.exe.endsWith(" (deleted)") ? e.exe.substring(0, e.exe.length() - " (deleted)".length()) : e.exe;
        if (!HostedRun.ENGINE.equals(base(exe))) {
            return false;
        }
        String arg0 = e.cmdline.split("\0", 2)[0];
        return !HostedRun.ENGINE.equals(base(arg0));
    }

    /** The xnuhosts of @all that belong to this app: its uid, not @self, not a zombie (or a process that has ended). */
    static List<Entry> ours(List<Entry> all, int uid, int self) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : all) {
            if (e.uid == uid && e.pid != self && e.state != 'Z' && e.state != 'X' && isEngine(e)) {
                out.add(e);
            }
        }
        return out;
    }

    private static boolean has(List<Entry> l, int pid) {
        for (Entry e : l) {
            if (e.pid == pid) {
                return true;
            }
        }
        return false;
    }

    /**
     * The main process of @tree, whose TERM is xnuhost's own shutdown: the pid in session/xnuhost.pid (@pidFile, 0 when there is
     * none) when it is in the tree; else the one process of the tree whose parent is not in it (the tree's root), when there is
     * exactly one; else 0 (a main that is gone leaves several tasks, each a root of its own: none is the main).
     */
    static int main(List<Entry> tree, int pidFile) {
        if (pidFile > 0 && has(tree, pidFile)) {
            return pidFile;
        }
        int root = 0, roots = 0;
        for (Entry e : tree) {
            if (!has(tree, e.ppid)) {
                root = e.pid;
                roots++;
            }
        }
        return roots == 1 ? root : 0;
    }

    // -- /proc

    /**
     * Every process under @proc ("/proc") that can be read: pid, parent, owner, state, command line, program file. One that
     * goes away while it is read, or whose files cannot be read (another uid's), is left out.
     */
    static List<Entry> read(File proc) {
        List<Entry> out = new ArrayList<>();
        File[] dirs = proc.listFiles();
        if (dirs == null) {
            return out;
        }
        for (File d : dirs) {
            String n = d.getName();
            if (n.isEmpty() || !Character.isDigit(n.charAt(0))) {
                continue;
            }
            Entry e = readOne(d);
            if (e != null) {
                out.add(e);
            }
        }
        return out;
    }

    private static final int CMDLINE_MAX = 8192;

    static Entry readOne(File dir) {
        try {
            int pid = Integer.parseInt(dir.getName());
            String st = new String(Files.readAllBytes(new File(dir, "stat").toPath()), StandardCharsets.ISO_8859_1);
            // "pid (comm) S ppid ...": comm may hold spaces and brackets, so from the last ")"
            String[] f = st.substring(st.lastIndexOf(')') + 2).split(" ");
            char state = f[0].isEmpty() ? '?' : f[0].charAt(0);
            int ppid = Integer.parseInt(f[1]);
            int uid = uidOf(new String(Files.readAllBytes(new File(dir, "status").toPath()), StandardCharsets.ISO_8859_1));
            byte[] cl = Files.readAllBytes(new File(dir, "cmdline").toPath());
            String cmd = new String(cl, 0, Math.min(cl.length, CMDLINE_MAX), StandardCharsets.ISO_8859_1);
            String exe = "";
            try {
                exe = Files.readSymbolicLink(new File(dir, "exe").toPath()).toString();
            } catch (IOException | RuntimeException e) {
                // another uid's, a kernel thread's, or a fake /proc without links: no program file
            }
            return new Entry(pid, ppid, uid, state, cmd, exe);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The real uid of /proc/pid/status's "Uid:\treal\teffective\t..." line; -1 when it is not there. */
    static int uidOf(String status) {
        for (String line : status.split("\n")) {
            if (line.startsWith("Uid:")) {
                String[] f = line.substring(4).trim().split("\\s+");
                try {
                    return Integer.parseInt(f[0]);
                } catch (NumberFormatException e) {
                    return -1;
                }
            }
        }
        return -1;
    }

    // -- before a Start

    enum Start {
        /** this app follows a run (or a stop): the running one is the guest, nothing from before */
        FOLLOWED,
        /** no xnuhost of ours is there */
        CLEAN,
        /** an xnuhost of ours is there and this app follows no run: it is ended before anything starts */
        LEFTOVER
    }

    static Start decide(boolean following, List<Entry> tree) {
        if (following) {
            return Start.FOLLOWED;
        }
        return tree.isEmpty() ? Start.CLEAN : Start.LEFTOVER;
    }

    // -- ending the tree

    /** The phone's side of ending the tree (the tests pass a fake). */
    interface Host {
        /** The xnuhosts of this app now (ours()). */
        List<Entry> list();

        /** The pid in session/xnuhost.pid, 0 when none. */
        int pidFile();

        void term(int pid);

        void kill(int pid);

        long now();

        void sleep(long ms) throws InterruptedException;
    }

    enum Outcome {
        /** nothing was there */
        NONE,
        /** the tree ended on TERM */
        TERM,
        /** KILL was needed */
        KILL,
        /** something is still there after KILL (or the wait was interrupted) */
        STUCK
    }

    static final class Result {
        final Outcome outcome;
        final long ms;
        final List<Entry> left;
        final String text;

        Result(Outcome outcome, long ms, List<Entry> left, String text) {
            this.outcome = outcome;
            this.ms = ms;
            this.left = left;
            this.text = text;
        }

        boolean gone() {
            return outcome != Outcome.STUCK;
        }
    }

    /**
     * Ends the xnuhost tree: TERM to the main one (to all of them when none is identifiable), up to @termMs for the list to
     * become empty (a main that has gone while tasks stay is followed by a TERM to those, once), then KILL to every one left, up to
     * @killMs more. The line says what happened.
     */
    static Result stopAll(Host h, long termMs, long killMs) {
        List<Entry> tree = h.list();
        if (tree.isEmpty()) {
            return new Result(Outcome.NONE, 0, tree, "no xnuhost is there");
        }
        long t0 = h.now();
        int main = main(tree, h.pidFile());
        try {
            if (main > 0) {
                h.term(main);
            } else {
                for (Entry e : tree) {
                    h.term(e.pid);
                }
            }
            boolean restTold = main <= 0;
            while (h.now() - t0 < termMs) {
                tree = h.list();
                if (tree.isEmpty()) {
                    return new Result(Outcome.TERM, h.now() - t0, tree, "the xnuhost from before ended " + (h.now() - t0) + " ms after TERM");
                }
                if (!restTold && !has(tree, main)) {
                    restTold = true;
                    for (Entry e : tree) {
                        h.term(e.pid);
                    }
                }
                h.sleep(POLL_MS);
            }
            tree = h.list();
            if (tree.isEmpty()) {
                return new Result(Outcome.TERM, h.now() - t0, tree, "the xnuhost from before ended " + (h.now() - t0) + " ms after TERM");
            }
            for (Entry e : tree) {
                h.kill(e.pid);
            }
            long k0 = h.now();
            while (h.now() - k0 < killMs) {
                tree = h.list();
                if (tree.isEmpty()) {
                    return new Result(Outcome.KILL, h.now() - t0, tree, "the xnuhost from before needed KILL after "
                            + termMs / 1000 + " s (it ended " + (h.now() - k0) + " ms later)");
                }
                h.sleep(POLL_MS);
            }
            tree = h.list();
            if (tree.isEmpty()) {
                return new Result(Outcome.KILL, h.now() - t0, tree, "the xnuhost from before needed KILL after " + termMs / 1000 + " s");
            }
            return new Result(Outcome.STUCK, h.now() - t0, tree, "still there after KILL (" + tree.size() + " processes): " + pids(tree));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            List<Entry> now = h.list();
            return new Result(now.isEmpty() ? Outcome.TERM : Outcome.STUCK, h.now() - t0, now, "interrupted while the xnuhost from before ended");
        }
    }

    static String pids(List<Entry> l) {
        StringBuilder b = new StringBuilder();
        for (Entry e : l) {
            b.append(b.length() == 0 ? "" : ", ").append(e.pid);
        }
        return b.toString();
    }

    /** The start's wording of an exit 2 that means a live xnuhost holds the store (the engine's own line). */
    static final String IN_USE_MARK = "is in use by another xnuhost";

    /** The start did not happen although the app looked first: the engine met a live one anyway (not a crash). */
    static final String IN_USE = "iOS 27 did not start: another xnuhost was still running and holds iOS 27's storage. "
            + "Turn it off with Stop, or restart the phone.";
}
