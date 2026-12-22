package com.asoft.ios;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The one line that tells why the app's process ended while an iOS 27 run was on (AppExit's "hosted" marker): Android's own
 * reason, from ActivityManager.getHistoricalProcessExitReasons, read at the next app start. It goes to the app's log, and
 * into the hosted crash report made after it (CrashReport.captureHosted). Pure (HostedExitLineTest): AppExit hands in the facts.
 */
final class HostedExitLine {
    private HostedExitLine() {}

    /** ApplicationExitInfo's facts for one process; null where Android kept none. */
    static final class Facts {
        int pid, reason, status, importance;
        long timeMs, pssKb, rssKb;
        String description = "";
    }

    private static String stamp(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(ms)) + " UTC";
    }

    /**
     * "app exit during an iOS 27 run: pid 123 LOW_MEMORY (3), status 0, importance 125, "description", PSS 512 MB, RSS 700 MB,
     * at 2026-12-10 12:00:00 UTC, 61 s after the run started". @oldPid: the marker's pid; @runStartedMs: when the marked run
     * started (0: not known); @x: the facts of that pid (null: Android kept none, or none for it; @sdk < 30 keeps none at all).
     */
    static String line(int oldPid, int sdk, Facts x, long runStartedMs) {
        String head = "app exit during an iOS 27 run: pid " + oldPid + " ";
        if (sdk < 30) {
            return head + "(Android " + sdk + " keeps no exit reasons)";
        }
        if (x == null) {
            return head + "(Android kept no exit reason for it)";
        }
        StringBuilder b = new StringBuilder(head);
        b.append(CrashText.exitName(x.reason)).append(", status ").append(x.status).append(", importance ").append(x.importance);
        if (x.description != null && !x.description.isEmpty()) {
            b.append(", \"").append(x.description.replace('\n', ' ').replace('\r', ' ')).append('"');
        }
        b.append(", PSS ").append(x.pssKb / 1024).append(" MB, RSS ").append(x.rssKb / 1024).append(" MB, at ").append(stamp(x.timeMs));
        if (runStartedMs > 0 && x.timeMs >= runStartedMs) {
            b.append(", ").append((x.timeMs - runStartedMs) / 1000).append(" s after the run started");
        }
        return b.toString();
    }
}
