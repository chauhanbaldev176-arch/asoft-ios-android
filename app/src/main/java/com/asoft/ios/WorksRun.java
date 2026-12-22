package com.asoft.ios;

import java.util.Map;

/**
 * What the app kept of a guest's run that got somewhere (WorksReport.store): the facts of the "works" report, and
 * what decides whether the run counts (good). One file per guest, written by RunStats while the run lives (iOS 27's by
 * HostedService, through {@link #hosted}), marked crashed by CrashReport when a record of a crash is written. Pure
 * (WorksRunTest).
 */
final class WorksRun {
    /** How long QEMU has to stay alive after the live view's first frame for the run to count: 10 minutes. */
    static final int GOOD_ALIVE_S = 600;

    /** "ios26", "ios16", "watch" or "ios27" (TestedPhones) */
    String guest = "";
    /** the app version it ran on (versionName) */
    String app = "";
    /** this run was a quick-save load, not a cold boot */
    boolean resumed;
    /** seconds from QEMU's start to the live view's first frame; -1 = never seen */
    int firstFrameS = -1;
    /** seconds QEMU had been alive at the last write */
    int aliveS;
    /** the run ended in a crash record */
    boolean crashed;
    /** the first-frame time of the newest cold boot / quick-save load on this app version; -1 = none */
    int coldS = -1, loadS = -1;
    /** the live view's newest fps (-1 = it was never drawing); the EL sampler's newest shares (-1 = none) */
    double fps = -1, halted = -1, el1 = -1, el0tcg = -1, el0nat = -1;
    /** the most changed frames the live view showed in any one second of the run (-1 = unknown, e.g. a file from before it was kept) */
    int peakFps = -1;
    /** guest RAM in MiB (0 = unknown) and the screen ("" = none or fixed) */
    int ramMiB;
    String screen = "";
    /** the highest thermal status seen during the run (PowerManager's 0..6; -1 = unknown) and the lowest MemAvailable (MB; -1) */
    int thermalMax = -1;
    long lowestAvailMb = -1;
    /** iOS 27 only: Android's child process limit when the run started (HostedPhantom.State's name; "" = not kept) */
    String limit = "";
    /** iOS 27 only: how it ran, {@link #ROOTLESS} (inside the app, HostedService) or {@link #ROOTED} (Android's UI stopped); "" = not kept */
    String mode = "";
    static final String ROOTLESS = "rootless", ROOTED = "rooted";

    /**
     * iOS 27's run as HostedService keeps it (WorksReport.keepHosted): null while it does not count yet (no first picture, or
     * younger than GOOD_ALIVE_S), else the run to write. iOS 27 always boots (it has no quick saves), so its cold-boot time is
     * this run's; there is no live-view fps of its own and no EL sampler, so those stay unknown (-1). @firstFrameS: seconds from
     * xnuhost's start to its "ready" (iOS drew its first picture), -1 = not yet; @screen: HostedPrefs.renderLabel; @limit:
     * HostedPhantom.State's name.
     */
    static WorksRun hosted(String app, int firstFrameS, int aliveS, int ramMiB, String screen, int thermalMax,
            long lowestAvailMb, String limit) {
        return hosted(app, firstFrameS, aliveS, ramMiB, screen, thermalMax, lowestAvailMb, limit, ROOTLESS);
    }

    /** As above, with the mode the run was in (ROOTLESS or ROOTED): HostedService, the one writer, runs inside the app, so it says ROOTLESS. */
    static WorksRun hosted(String app, int firstFrameS, int aliveS, int ramMiB, String screen, int thermalMax,
            long lowestAvailMb, String limit, String mode) {
        if (firstFrameS < 0 || aliveS < GOOD_ALIVE_S) {
            return null;
        }
        WorksRun r = new WorksRun();
        r.guest = TestedPhones.IOS27;
        r.app = app;
        r.firstFrameS = firstFrameS;
        r.aliveS = aliveS;
        r.coldS = firstFrameS;
        r.ramMiB = ramMiB;
        r.screen = screen == null ? "" : screen;
        r.thermalMax = thermalMax;
        r.lowestAvailMb = lowestAvailMb;
        r.limit = limit == null ? "" : limit;
        r.mode = mode == null ? "" : mode;
        return r;
    }

    /** A rooted session longer than this (30 days) is a wrong clock, not a run. */
    private static final long ROOTED_MAX_S = 30L * 24 * 3600;

    /**
     * iOS 27's run in rooted mode, from the numbers the return recorded (RootedReturn.Run): null when they cannot be
     * read as a run (no start, a first picture before the start or after the end, an end before the start, a clock gone
     * wrong) or when it does not count (hosted: no first picture, or shorter than GOOD_ALIVE_S). The session records
     * neither the RAM nor the thermal state nor MemAvailable, so those stay unknown, and the child process limit does
     * not apply (Android's UI is stopped): it stays "".
     */
    static WorksRun rooted(String app, RootedReturn.Run run) {
        if (run == null || run.start <= 0 || run.end < run.start || run.end - run.start > ROOTED_MAX_S
                || run.ready != 0 && (run.ready < run.start || run.ready > run.end)) {
            return null;
        }
        // ready 0 = iOS drew nothing
        int firstFrameS = run.ready == 0 ? -1 : (int) (run.ready - run.start);
        return hosted(app, firstFrameS, (int) (run.end - run.start), 0, "", -1, -1, "", ROOTED);
    }

    /**
     * Whether a rooted session that ended at @endS (epoch seconds) takes the place of the kept run @old, which was written at
     * @oldWrittenS: as with iOS 27's rootless run (WorksReport.keepHosted) the newest run that counts is the kept one, so it does
     * unless @old is a good run of @app written after the session ended (a rootless run since, or this very session kept
     * before: the app reads a session's numbers more than once).
     */
    static boolean rootedReplaces(WorksRun old, long oldWrittenS, String app, long endS) {
        return old == null || !old.good(app) || oldWrittenS < endS;
    }

    /** The run counts: on this app version, a first frame, alive long enough, no crash record. */
    boolean good(String appVersion) {
        return app.equals(appVersion) && firstFrameS >= 0 && aliveS >= GOOD_ALIVE_S && !crashed;
    }

    String toJson() {
        StringBuilder b = new StringBuilder("{");
        b.append("\"guest\":").append(MiniJson.quote(guest));
        b.append(",\"app\":").append(MiniJson.quote(app));
        b.append(",\"resumed\":").append(resumed);
        b.append(",\"firstFrameS\":").append(firstFrameS);
        b.append(",\"aliveS\":").append(aliveS);
        b.append(",\"crashed\":").append(crashed);
        b.append(",\"coldS\":").append(coldS);
        b.append(",\"loadS\":").append(loadS);
        b.append(",\"fps\":").append(fps);
        b.append(",\"peakFps\":").append(peakFps);
        b.append(",\"halted\":").append(halted);
        b.append(",\"el1\":").append(el1);
        b.append(",\"el0tcg\":").append(el0tcg);
        b.append(",\"el0nat\":").append(el0nat);
        b.append(",\"ramMiB\":").append(ramMiB);
        b.append(",\"screen\":").append(MiniJson.quote(screen));
        b.append(",\"thermalMax\":").append(thermalMax);
        b.append(",\"lowestAvailMb\":").append(lowestAvailMb);
        b.append(",\"limit\":").append(MiniJson.quote(limit));
        b.append(",\"mode\":").append(MiniJson.quote(mode));
        return b.append('}').toString();
    }

    /** The run kept in @json; null when it is not one (a damaged file counts as no run). */
    static WorksRun fromJson(String json) {
        Object o = MiniJson.parse(json);
        if (!(o instanceof Map)) {
            return null;
        }
        Map<?, ?> m = (Map<?, ?>) o;
        WorksRun r = new WorksRun();
        r.guest = MiniJson.str(m, "guest");
        r.app = MiniJson.str(m, "app");
        r.resumed = MiniJson.bool(m, "resumed");
        r.firstFrameS = (int) MiniJson.num(m, "firstFrameS", -1);
        r.aliveS = (int) MiniJson.num(m, "aliveS", 0);
        r.crashed = MiniJson.bool(m, "crashed");
        r.coldS = (int) MiniJson.num(m, "coldS", -1);
        r.loadS = (int) MiniJson.num(m, "loadS", -1);
        r.fps = MiniJson.num(m, "fps", -1);
        r.peakFps = (int) MiniJson.num(m, "peakFps", -1);
        r.halted = MiniJson.num(m, "halted", -1);
        r.el1 = MiniJson.num(m, "el1", -1);
        r.el0tcg = MiniJson.num(m, "el0tcg", -1);
        r.el0nat = MiniJson.num(m, "el0nat", -1);
        r.ramMiB = (int) MiniJson.num(m, "ramMiB", 0);
        r.screen = MiniJson.str(m, "screen");
        r.thermalMax = (int) MiniJson.num(m, "thermalMax", -1);
        r.lowestAvailMb = (long) MiniJson.num(m, "lowestAvailMb", -1);
        r.limit = MiniJson.str(m, "limit");
        r.mode = MiniJson.str(m, "mode");
        return r.guest.isEmpty() ? null : r;
    }
}
