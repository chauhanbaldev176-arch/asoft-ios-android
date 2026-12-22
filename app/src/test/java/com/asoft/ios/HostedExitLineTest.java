package com.asoft.ios;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** HostedExitLine: the one line about Android's reason for the end of the app's process during an iOS 27 run. */
public class HostedExitLineTest {
    private static HostedExitLine.Facts facts() {
        HostedExitLine.Facts f = new HostedExitLine.Facts();
        f.pid = 4321;
        f.reason = CrashText.EXIT_LOW_MEMORY;
        f.status = 0;
        f.importance = 125;
        f.pssKb = 512 * 1024;
        f.rssKb = 700 * 1024;
        f.timeMs = 1_765_368_000_000L;          // 2025-12-10 12:00:00 UTC
        f.description = "lmkd";
        return f;
    }

    @Test
    public void theLineHasReasonStatusImportanceMemoryAndTime() {
        String l = HostedExitLine.line(4321, 34, facts(), 1_765_368_000_000L - 61_000);
        assertEquals("app exit during an iOS 27 run: pid 4321 LOW_MEMORY (3), status 0, importance 125, \"lmkd\", PSS 512 MB, RSS 700 MB, "
                + "at 2025-12-10 12:00:00 UTC, 61 s after the run started", l);
        assertFalse(l.contains("\n"));
    }

    @Test
    public void aDescriptionWithNewlinesStaysOnOneLine() {
        HostedExitLine.Facts f = facts();
        f.description = "a\nb\r\nc";
        assertFalse(HostedExitLine.line(1, 34, f, 0).contains("\n"));
        assertFalse(HostedExitLine.line(1, 34, f, 0).contains("\r"));
    }

    @Test
    public void noDescriptionAndNoStartLeavesThoseParts() {
        HostedExitLine.Facts f = facts();
        f.description = null;
        String l = HostedExitLine.line(4321, 34, f, 0);
        assertFalse(l, l.contains("\"") || l.contains("after the run started"));
        assertTrue(l.contains("LOW_MEMORY (3)"));
    }

    @Test
    public void whereAndroidKeptNothingTheLineSaysSo() {
        assertEquals("app exit during an iOS 27 run: pid 77 (Android kept no exit reason for it)", HostedExitLine.line(77, 34, null, 5));
        assertEquals("app exit during an iOS 27 run: pid 77 (Android 29 keeps no exit reasons)", HostedExitLine.line(77, 29, facts(), 5));
    }

    @Test
    public void theReportHeaderCarriesTheLineOnlyWhenThereIsOne() {
        HostedCrash.End e = new HostedCrash.End();
        HostedCrash.Phone p = new HostedCrash.Phone();
        assertFalse(HostedCrash.header(127, e, "c", null, p).containsKey("last_app_exit"));
        p.appExit = "app exit during an iOS 27 run: pid 1 (Android kept no exit reason for it)";
        assertEquals(p.appExit, HostedCrash.header(127, e, "c", null, p).get("last_app_exit"));
    }
}
