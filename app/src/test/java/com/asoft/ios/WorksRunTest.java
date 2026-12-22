package com.asoft.ios;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WorksRunTest {
    private static WorksRun run() {
        WorksRun r = new WorksRun();
        r.guest = "ios26";
        r.app = "0.1.6";
        r.firstFrameS = 130;
        r.aliveS = 600;
        return r;
    }

    @Test
    public void goodNeedsThisAppVersionAFirstFrameTenMinutesAndNoCrash() {
        assertTrue(run().good("0.1.6"));
        assertFalse(run().good("0.1.7"));
        WorksRun r = run();
        r.firstFrameS = -1;
        assertFalse(r.good("0.1.6"));
        r = run();
        r.firstFrameS = 0;
        assertTrue(r.good("0.1.6"));
        r = run();
        r.aliveS = WorksRun.GOOD_ALIVE_S - 1;
        assertFalse(r.good("0.1.6"));
        r = run();
        r.crashed = true;
        assertFalse(r.good("0.1.6"));
    }

    @Test
    public void roundTripKeepsEveryField() {
        WorksRun r = run();
        r.resumed = true;
        r.crashed = true;
        r.coldS = 125;
        r.loadS = 20;
        r.fps = 12.5;
        r.peakFps = 9;
        r.halted = 3;
        r.el1 = 60;
        r.el0tcg = 7;
        r.el0nat = 30;
        r.ramMiB = 4096;
        r.screen = "2x (786x1704)";
        r.thermalMax = 3;
        r.lowestAvailMb = 1900;
        WorksRun b = WorksRun.fromJson(r.toJson());
        assertNotNull(b);
        assertEquals("ios26", b.guest);
        assertEquals("0.1.6", b.app);
        assertTrue(b.resumed);
        assertTrue(b.crashed);
        assertEquals(130, b.firstFrameS);
        assertEquals(600, b.aliveS);
        assertEquals(125, b.coldS);
        assertEquals(20, b.loadS);
        assertEquals(12.5, b.fps, 0.001);
        assertEquals(9, b.peakFps);
        assertEquals(3, b.halted, 0.001);
        assertEquals(60, b.el1, 0.001);
        assertEquals(7, b.el0tcg, 0.001);
        assertEquals(30, b.el0nat, 0.001);
        assertEquals(4096, b.ramMiB);
        assertEquals("2x (786x1704)", b.screen);
        assertEquals(3, b.thermalMax);
        assertEquals(1900, b.lowestAvailMb);
    }

    @Test
    public void aFileWithoutPeakFpsParsesWithItUnknown() {
        WorksRun r = run();
        r.peakFps = 7;
        String json = r.toJson();
        assertTrue(json.contains(",\"peakFps\":7"));
        WorksRun b = WorksRun.fromJson(json.replace(",\"peakFps\":7", ""));
        assertNotNull(b);
        assertEquals(-1, b.peakFps);
        assertEquals(-1, run().peakFps);
    }

    @Test
    public void hostedKeepsIos27sRunOnceItCounts() {
        assertNull(WorksRun.hosted("0.1.8", -1, 3600, 4096, "Full", 1, 1200, "LIFTED"));
        assertNull(WorksRun.hosted("0.1.8", 65, WorksRun.GOOD_ALIVE_S - 1, 4096, "Full", 1, 1200, "LIFTED"));
        WorksRun r = WorksRun.hosted("0.1.8", 65, WorksRun.GOOD_ALIVE_S, 4096, "Fast", 2, 1200, "MONITOR_OFF");
        assertNotNull(r);
        assertEquals("ios27", r.guest);
        assertEquals("0.1.8", r.app);
        assertEquals(65, r.firstFrameS);
        assertEquals(65, r.coldS);
        // every run is a boot, and iOS 27 has no quick saves, no live-view fps of its own and no EL sampler
        assertFalse(r.resumed);
        assertEquals(-1, r.loadS);
        assertEquals(-1, r.fps, 0.001);
        assertEquals(-1, r.peakFps);
        assertEquals(-1, r.halted, 0.001);
        assertEquals(4096, r.ramMiB);
        assertEquals("Fast", r.screen);
        assertEquals(2, r.thermalMax);
        assertEquals(1200, r.lowestAvailMb);
        assertEquals("MONITOR_OFF", r.limit);
        assertFalse(r.crashed);
        assertTrue(r.good("0.1.8"));
        WorksRun b = WorksRun.fromJson(r.toJson());
        assertNotNull(b);
        assertEquals("ios27", b.guest);
        assertEquals("MONITOR_OFF", b.limit);
        assertEquals(WorksRun.ROOTLESS, r.mode);
        assertEquals(WorksRun.ROOTLESS, b.mode);
        assertEquals(65, b.coldS);
        assertTrue(b.good("0.1.8"));
    }

    @Test
    public void aFileWithoutTheLimitParsesWithItEmpty() {
        String json = run().toJson();
        assertTrue(json.contains(",\"limit\":\"\""));
        WorksRun b = WorksRun.fromJson(json.replace(",\"limit\":\"\"", ""));
        assertNotNull(b);
        assertEquals("", b.limit);
    }

    @Test
    public void aDamagedFileIsNoRun() {
        String json = run().toJson();
        assertNull(WorksRun.fromJson(null));
        assertNull(WorksRun.fromJson(""));
        assertNull(WorksRun.fromJson(json.substring(0, json.length() / 2)));
        assertNull(WorksRun.fromJson("[1,2]"));
        assertNull(WorksRun.fromJson("{}"));
        assertNull(WorksRun.fromJson(json + "x"));
    }

    private static RootedReturn.Run session(long start, long ready, long end) {
        return new RootedReturn.Run(start, ready, end);
    }

    @Test
    public void aRootedSessionThatDrewAndRanLongEnoughCounts() {
        WorksRun r = WorksRun.rooted("0.1.9.3", session(1_000_000, 1_000_072, 1_000_000 + WorksRun.GOOD_ALIVE_S));
        assertNotNull(r);
        assertEquals("ios27", r.guest);
        assertEquals(WorksRun.ROOTED, r.mode);
        assertEquals(72, r.firstFrameS);
        assertEquals(72, r.coldS);
        assertEquals(WorksRun.GOOD_ALIVE_S, r.aliveS);
        // what the session did not record stays unknown
        assertEquals(0, r.ramMiB);
        assertEquals("", r.screen);
        assertEquals(-1, r.thermalMax);
        assertEquals(-1, r.lowestAvailMb);
        assertEquals("", r.limit);
        assertEquals(-1, r.fps, 0);
        assertFalse(r.resumed);
        assertTrue(r.good("0.1.9.3"));
        assertFalse(r.good("0.1.9.4"));
        WorksRun b = WorksRun.fromJson(r.toJson());
        assertNotNull(b);
        assertEquals(WorksRun.ROOTED, b.mode);
    }

    @Test
    public void aRootedSessionThatDoesNotCountLeavesNothing() {
        // a first picture, but not alive long enough
        assertNull(WorksRun.rooted("1", session(1000, 1072, 1000 + WorksRun.GOOD_ALIVE_S - 1)));
        // long enough, but iOS drew nothing
        assertNull(WorksRun.rooted("1", session(1000, 0, 1000 + 3600)));
        // numbers that cannot be read as a run
        assertNull(WorksRun.rooted("1", null));
        assertNull(WorksRun.rooted("1", session(0, 0, 5000)));
        assertNull(WorksRun.rooted("1", session(2000, 1000, 5000)));      // first picture before the start
        assertNull(WorksRun.rooted("1", session(1000, 9000, 5000)));      // first picture after the end
        assertNull(WorksRun.rooted("1", session(5000, 6000, 4000)));      // end before the start
        assertNull(WorksRun.rooted("1", session(1000, 1072, 1000 + 31L * 24 * 3600)));   // a clock gone wrong
    }

    @Test
    public void aRootedSessionReplacesTheKeptRunUnlessThatIsNewerAndGood() {
        WorksRun good = WorksRun.hosted("1", 70, 700, 4096, "", 1, 1000, "IN_FORCE");
        // nothing kept, or a kept run of another version or one that crashed: the session's run is kept
        assertTrue(WorksRun.rootedReplaces(null, 0, "1", 5000));
        assertTrue(WorksRun.rootedReplaces(good, 9000, "2", 5000));
        WorksRun crashed = WorksRun.hosted("1", 70, 700, 4096, "", 1, 1000, "IN_FORCE");
        crashed.crashed = true;
        assertTrue(WorksRun.rootedReplaces(crashed, 9000, "1", 5000));
        // a good run written before the session ended is an older run: the session's takes its place
        assertTrue(WorksRun.rootedReplaces(good, 4999, "1", 5000));
        // a good run written after it (a rootless run since, or this session kept already) stays
        assertFalse(WorksRun.rootedReplaces(good, 5000, "1", 5000));
        assertFalse(WorksRun.rootedReplaces(good, 9000, "1", 5000));
    }
}
