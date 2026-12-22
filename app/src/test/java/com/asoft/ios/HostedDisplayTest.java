package com.asoft.ios;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/** iOS 27's display setting (HostedDisplay): the screen it is drawn for, the UI size, and what xnuhost is told. */
public class HostedDisplayTest {
    private static final int[] S25_ULTRA = {1440, 3120}, FOLD_INNER = {1968, 2184}, FOLD_COVER = {1080, 2520};

    // -- the automatic size

    @Test
    public void onTheS25UltraAutomaticDrawsWhatEveryRunDrewBefore() {
        // fast, the default: 960 x 2080 at @2x, 480 x 1040 points (the frame xnuhost made from its own 1440 x 3120)
        HostedDisplay.Plan fast = HostedDisplay.plan(HostedDisplay.AUTO, 100, true, S25_ULTRA);
        assertEquals(960, fast.frameW());
        assertEquals(2080, fast.frameH());
        assertEquals(2, fast.scale);
        assertEquals(Arrays.asList("width=1440", "height=3120", "render=fast"), fast.sets());
        HostedDisplay.Plan full = HostedDisplay.plan(HostedDisplay.AUTO, 100, false, S25_ULTRA);
        assertEquals(1440, full.frameW());
        assertEquals(3120, full.frameH());
        assertEquals(3, full.scale);
        // the full-quality command has no render setting at all (xnuhost's unset is full)
        assertEquals(Arrays.asList("width=1440", "height=3120"), full.sets());
    }

    @Test
    public void onAFoldableAutomaticIsTheScreenTheStartWasAskedOn() {
        // unfolded: the inner screen, filled (the run of 2026-12-10 on the Z Fold 7: 1312 x 1456 at @2x, 656 x 728 points)
        HostedDisplay.Plan inner = HostedDisplay.plan(HostedDisplay.AUTO, 100, true, FOLD_INNER);
        assertEquals(656, inner.pointsW);
        assertEquals(728, inner.pointsH);
        assertEquals(1312, inner.frameW());
        assertEquals(1456, inner.frameH());
        assertEquals(Arrays.asList("width=1968", "height=2184", "render=fast"), inner.sets());
        // folded: the cover screen
        HostedDisplay.Plan cover = HostedDisplay.plan(HostedDisplay.AUTO, 100, true, FOLD_COVER);
        assertEquals(360, cover.pointsW);
        assertEquals(840, cover.pointsH);
        assertEquals(Arrays.asList("width=1080", "height=2520", "render=fast"), cover.sets());
        assertTrue(inner.note(), inner.note().contains("this screen 1968x2184") && inner.note().contains("1312x1456 at @2x (656x728 points)"));
    }

    @Test
    public void aScreenHeldSidewaysOrNotReadIsStillAnUprightFrame() {
        // a tablet's panel is wider than high; iOS's screen is upright
        HostedDisplay.Plan p = HostedDisplay.plan(HostedDisplay.AUTO, 100, false, new int[] {2560, 1600});
        assertEquals(1600, p.panelW);
        assertEquals(2560, p.panelH);
        // no screen read: the size of before this setting
        HostedDisplay.Plan none = HostedDisplay.plan(HostedDisplay.AUTO, 100, true, null);
        assertEquals(HostedDisplay.CLASSIC_W, none.panelW);
        assertEquals(HostedDisplay.CLASSIC_H, none.panelH);
        assertTrue(none.note(), none.note().contains("no screen was read"));
        HostedDisplay.Plan nonsense = HostedDisplay.plan(HostedDisplay.AUTO, 100, true, new int[] {0, 0});
        assertEquals(HostedDisplay.CLASSIC_W, nonsense.panelW);
    }

    @Test
    public void aScreenTooSmallForIosGetsTheSizeOfBefore() {
        // a flip phone's cover screen: 240 x 249 points at 100 %
        HostedDisplay.Plan p = HostedDisplay.plan(HostedDisplay.AUTO, 100, true, new int[] {720, 748});
        assertEquals(HostedDisplay.CLASSIC_W, p.panelW);
        assertEquals(HostedDisplay.CLASSIC_H, p.panelH);
        assertTrue(p.note(), p.note().contains("too small"));
    }

    @Test
    public void sidesThatAreNoThirdsAreRoundedDownToEvenPoints() {
        HostedDisplay.Plan p = HostedDisplay.plan(HostedDisplay.AUTO, 100, true, new int[] {1080, 2408});
        assertEquals(360, p.pointsW);
        assertEquals(802, p.pointsH);
        // the frame at three pixels a point always has a two-thirds frame for render=fast
        for (int[] screen : new int[][] {{1080, 2408}, {1081, 2401}, {1344, 2992}, {1812, 2176}}) {
            for (int zoom : HostedDisplay.ZOOMS) {
                HostedDisplay.Plan q = HostedDisplay.plan(HostedDisplay.AUTO, zoom, true, screen);
                assertEquals(0, q.pointsW % 2);
                assertEquals(0, q.pointsH % 2);
                assertTrue(q.frameW() <= q.panelW && q.frameH() <= q.panelH);
            }
        }
    }

    // -- a fixed size

    @Test
    public void aChosenSizeWinsOverTheScreen() {
        HostedDisplay.Plan p = HostedDisplay.plan("1968x2184", 100, true, FOLD_COVER);
        assertEquals(1968, p.panelW);
        assertEquals(2184, p.panelH);
        assertTrue(p.note(), p.note().contains("the chosen size 1968x2184"));
        // a setting that is no size is the automatic one
        assertEquals(1080, HostedDisplay.plan("nonsense", 100, true, FOLD_COVER).panelW);
    }

    @Test
    public void sizesAreReadHoweverTheyAreTyped() {
        assertArrayEquals(new int[] {1968, 2184}, HostedDisplay.parseSize("1968x2184"));
        assertArrayEquals(new int[] {1968, 2184}, HostedDisplay.parseSize(" 1968 X 2184 "));
        assertArrayEquals(new int[] {1968, 2184}, HostedDisplay.parseSize("1968 × 2184"));
        assertArrayEquals(new int[] {1968, 2184}, HostedDisplay.parseSize("2184, 1968"));
        assertNull(HostedDisplay.parseSize(null));
        assertNull(HostedDisplay.parseSize(""));
        assertNull(HostedDisplay.parseSize("auto"));
        assertNull(HostedDisplay.parseSize("1968"));
        assertNull(HostedDisplay.parseSize("1968x2184x3"));
        assertNull(HostedDisplay.parseSize("100x200"));
        assertNull(HostedDisplay.parseSize("9000x9000"));
        assertNull(HostedDisplay.parseSize("-1968x2184"));
        assertEquals("auto", HostedDisplay.cleanSize(null));
        assertEquals("auto", HostedDisplay.cleanSize("auto"));
        assertEquals("auto", HostedDisplay.cleanSize("x"));
        assertEquals("1968x2184", HostedDisplay.cleanSize("2184 x 1968"));
    }

    // -- the UI size

    @Test
    public void aSmallerUiGivesIosMorePointsOnTheSameScreen() {
        int last = 0;
        for (int zoom : HostedDisplay.ZOOMS) {                // largest UI first
            HostedDisplay.Plan p = HostedDisplay.plan(HostedDisplay.AUTO, zoom, true, FOLD_INNER);
            assertEquals(zoom, p.zoom);
            assertTrue(zoom + " %: " + p.pointsW, p.pointsW > last);
            last = p.pointsW;
        }
        // 125 %: 524 x 582 points; 75 %: 874 x 970
        assertEquals(524, HostedDisplay.plan(HostedDisplay.AUTO, 125, true, FOLD_INNER).pointsW);
        assertEquals(874, HostedDisplay.plan(HostedDisplay.AUTO, 75, true, FOLD_INNER).pointsW);
        assertEquals(970, HostedDisplay.plan(HostedDisplay.AUTO, 75, true, FOLD_INNER).pointsH);
    }

    @Test
    public void theSmallestUiIsThePanelsOwnPixelsAtTwoAPoint() {
        HostedDisplay.Plan p = HostedDisplay.plan(HostedDisplay.AUTO, 67, true, FOLD_INNER);
        assertEquals(984, p.pointsW);
        assertEquals(1092, p.pointsH);
        assertEquals(1968, p.frameW());
        assertEquals(2184, p.frameH());
        // xnuhost is told the frame at three a point and render=fast, its two existing paths; never scale=
        assertEquals(Arrays.asList("width=2952", "height=3276", "render=fast"), p.sets());
    }

    @Test
    public void fullIsThreePixelsAPointOnlyWhereTheScreenHasThem() {
        assertEquals(3, HostedDisplay.plan(HostedDisplay.AUTO, 125, false, FOLD_INNER).scale);
        assertEquals(3, HostedDisplay.plan(HostedDisplay.AUTO, 100, false, FOLD_INNER).scale);
        // under 100 % three a point would be more pixels than the panel has: two, as fast
        for (int zoom : new int[] {85, 75, 67}) {
            HostedDisplay.Plan full = HostedDisplay.plan(HostedDisplay.AUTO, zoom, false, FOLD_INNER);
            assertEquals(2, full.scale);
            assertEquals(HostedDisplay.plan(HostedDisplay.AUTO, zoom, true, FOLD_INNER).sets(), full.sets());
        }
        for (int zoom : HostedDisplay.ZOOMS) {
            assertEquals(2, HostedDisplay.plan(HostedDisplay.AUTO, zoom, true, FOLD_INNER).scale);
        }
    }

    @Test
    public void aUiSizeThatLeavesTooFewPointsGoesBackToTheDefault() {
        // 1080 wide at 125 % would be 288 points; at 100 % it is 360
        HostedDisplay.Plan p = HostedDisplay.plan(HostedDisplay.AUTO, 125, true, FOLD_COVER);
        assertEquals(100, p.zoom);
        assertEquals(360, p.pointsW);
        // a stored value that is none of the offered ones is the nearest
        assertEquals(100, HostedDisplay.clampZoom(0));
        assertEquals(100, HostedDisplay.clampZoom(104));
        assertEquals(85, HostedDisplay.clampZoom(90));
        assertEquals(67, HostedDisplay.clampZoom(10));
        assertEquals(125, HostedDisplay.clampZoom(400));
    }

    // -- the command line

    @Test
    public void thePlansSettingsAreOnesTheCommandTakes() {
        for (int[] screen : new int[][] {S25_ULTRA, FOLD_INNER, FOLD_COVER, null}) {
            for (int zoom : HostedDisplay.ZOOMS) {
                for (boolean fast : new boolean[] {true, false}) {
                    List<String> sets = HostedDisplay.plan(HostedDisplay.AUTO, zoom, fast, screen).sets();
                    List<String> cmd = HostedRun.command("/lib/libxnuhost.so", new java.io.File("/i"), new java.io.File("/d"),
                            new java.io.File("/s"), 4096, sets);
                    for (String s : sets) {
                        int at = cmd.indexOf(s);
                        assertTrue(cmd.toString(), at > 0 && "--set".equals(cmd.get(at - 1)));
                    }
                    assertFalse(cmd.toString(), cmd.toString().contains("scale="));
                }
            }
        }
    }

    // -- the page's and the menu's texts

    @Test
    public void theMenuNamesWhatDiffersFromTheUsual() {
        assertEquals("Display: automatic…", HostedDisplay.menuItem("auto", 100, true));
        assertEquals("Display: automatic, sharper…", HostedDisplay.menuItem("auto", 100, false));
        assertEquals("Display: 1500 × 2000, UI 125 %, sharper…", HostedDisplay.menuItem("1500x2000", 125, false));
        // under 100 % there is no sharper picture: two pixels a point either way
        assertEquals("Display: automatic, UI 75 %…", HostedDisplay.menuItem("auto", 75, true));
        assertEquals("Display: 1968 × 2184, UI 75 %…", HostedDisplay.menuItem("1968x2184", 75, false));
        assertEquals("1968 × 2184", HostedDisplay.sizeName("1968x2184"));
    }

    @Test
    public void aTypedSizeIsTakenUprightFrom960By1440UpTo8000ASide() {
        assertArrayEquals(new int[] {1500, 2000}, HostedDisplay.typedSize("1500", "2000"));
        assertArrayEquals(new int[] {1080, 2400}, HostedDisplay.typedSize("2400", " 1080 "));
        assertArrayEquals(new int[] {960, 1440}, HostedDisplay.typedSize("960", "1440"));
        assertNull(HostedDisplay.typedError("960", "1440"));
        assertNull(HostedDisplay.typedSize("959", "1440"));
        assertEquals(HostedDisplay.TYPED_TOO_SMALL, HostedDisplay.typedError("959", "1440"));
        assertEquals(HostedDisplay.TYPED_TOO_SMALL, HostedDisplay.typedError("1000", "1400"));
        assertEquals(HostedDisplay.TYPED_TOO_SMALL, HostedDisplay.typedError("12", "34"));
        assertEquals(HostedDisplay.TYPED_TOO_SMALL, HostedDisplay.typedError("", "2000"));
        assertArrayEquals(new int[] {8000, 8000}, HostedDisplay.typedSize("8000", "8000"));
        assertNull(HostedDisplay.typedSize("8001", "2000"));
        assertEquals(HostedDisplay.TYPED_TOO_LARGE, HostedDisplay.typedError("8001", "2000"));
        assertEquals(HostedDisplay.TYPED_TOO_LARGE, HostedDisplay.typedError("100", "9999"));
        assertEquals("In pixels, from 960 × 1440 up to 8000 a side.", HostedDisplay.TYPED_HINT);
        assertEquals("Too small for iOS 27. The short side needs at least 960 pixels, the long side 1440.", HostedDisplay.TYPED_TOO_SMALL);
        // whatever the page takes, a start draws for it as typed
        assertEquals("the chosen size", HostedDisplay.plan("960x1440", 100, true, FOLD_INNER).source);
    }

    @Test
    public void everyUiSizeHasANameAndThePageKnowsWhichOnesAScreenCanUse() {
        assertEquals("Larger", HostedDisplay.zoomName(125));
        assertEquals("Default", HostedDisplay.zoomName(100));
        assertEquals("A little smaller", HostedDisplay.zoomName(85));
        assertEquals("Smaller", HostedDisplay.zoomName(75));
        assertEquals("Smallest", HostedDisplay.zoomName(67));
        assertArrayEquals(new int[] {874, 970}, HostedDisplay.pointsAt(FOLD_INNER, 75));
        assertArrayEquals(new int[] {360, 840}, HostedDisplay.pointsAt(FOLD_COVER, 100));
        for (int z : HostedDisplay.ZOOMS) {
            assertTrue(z + " %", HostedDisplay.usable(FOLD_INNER, z));
            // usable is exactly: a start keeps this UI size
            assertEquals(z + " %", HostedDisplay.usable(FOLD_COVER, z), HostedDisplay.plan("auto", z, true, FOLD_COVER).zoom == z);
        }
        // 125 % on the cover screen would be 288 points wide
        assertFalse(HostedDisplay.usable(FOLD_COVER, 125));
        assertTrue(HostedDisplay.usable(FOLD_COVER, 85));
        // the two-column note starts at the one size it was seen at
        assertEquals(HostedDisplay.TWO_COLUMN_POINTS_W, HostedDisplay.pointsAt(FOLD_INNER, 75)[0]);
        assertTrue(HostedDisplay.pointsAt(FOLD_INNER, 100)[0] < HostedDisplay.TWO_COLUMN_POINTS_W);
    }

    @Test
    public void thePageSaysWhatTheNextStartDraws() {
        HostedDisplay.Plan auto = HostedDisplay.plan(HostedDisplay.AUTO, 100, true, FOLD_INNER);
        assertFalse(auto.fallback());
        assertEquals("Drawn as 1312 × 1456 pixels for this screen", HostedDisplay.shortDetail(auto, "auto"));
        assertEquals("iOS 27 draws 1312 × 1456 pixels, two for each point, for this screen (1968 × 2184).",
                HostedDisplay.longDetail(auto, "auto", FOLD_INNER));
        HostedDisplay.Plan full = HostedDisplay.plan(HostedDisplay.AUTO, 100, false, FOLD_COVER);
        assertEquals("iOS 27 draws 1080 × 2520 pixels, three for each point, for this screen (1080 × 2520).",
                HostedDisplay.longDetail(full, "auto", FOLD_COVER));
        // a fixed size on another screen sits in it as large as it fits; on its own screen it fills it
        HostedDisplay.Plan fixed = HostedDisplay.plan("1080x2520", 100, true, FOLD_INNER);
        assertEquals("Drawn as 720 × 1680 pixels for 1080 × 2520", HostedDisplay.shortDetail(fixed, "1080x2520"));
        assertEquals("iOS 27 draws 720 × 1680 pixels, two for each point, for the size you set (1080 × 2520). "
                + "It is shown as large as it fits on this screen.", HostedDisplay.longDetail(fixed, "1080x2520", FOLD_INNER));
        assertEquals("iOS 27 draws 720 × 1680 pixels, two for each point, for the size you set (1080 × 2520).",
                HostedDisplay.longDetail(fixed, "1080x2520", FOLD_COVER));
    }

    @Test
    public void thePageSaysWhyAStartDrawsForTheTallIphoneInstead() {
        HostedDisplay.Plan unread = HostedDisplay.plan(HostedDisplay.AUTO, 100, true, null);
        assertTrue(unread.fallback());
        assertEquals("This screen could not be read, so 1440 × 3120 is used", HostedDisplay.fallbackLine(unread));
        assertEquals(HostedDisplay.fallbackLine(unread), HostedDisplay.shortDetail(unread, "auto"));
        assertEquals("iOS 27 draws 960 × 2080 pixels, two for each point, for 1440 × 3120.", HostedDisplay.longDetail(unread, "auto", null));
        // a flip phone's cover screen
        int[] flip = {720, 748};
        HostedDisplay.Plan small = HostedDisplay.plan(HostedDisplay.AUTO, 100, true, flip);
        assertTrue(small.fallback());
        assertEquals("720 × 748 is too small for iOS 27, so 1440 × 3120 is used", HostedDisplay.fallbackLine(small));
        // and that screen picked from the list
        HostedDisplay.Plan picked = HostedDisplay.plan("720x748", 100, true, FOLD_INNER);
        assertTrue(picked.fallback());
        assertEquals("720 × 748 is too small for iOS 27, so 1440 × 3120 is used", HostedDisplay.shortDetail(picked, "720x748"));
    }

    @Test
    public void aFrameStartedForTheOtherScreenIsNoticed() {
        // the cover screen's frame on the unfolded inner screen: a strip of under half of it
        assertTrue(HostedDisplay.otherScreen(720, 1680, 1968, 2184));
        // the inner screen's frame on the cover screen
        assertTrue(HostedDisplay.otherScreen(1312, 1456, 1080, 2520));
        // the frame of before this setting on the inner screen
        assertTrue(HostedDisplay.otherScreen(960, 2080, 1968, 2184));
        // its own screen, also with a few pixels lost to rounding or a cutout
        assertFalse(HostedDisplay.otherScreen(1312, 1456, 1968, 2184));
        assertFalse(HostedDisplay.otherScreen(720, 1604, 1080, 2408));
        assertFalse(HostedDisplay.otherScreen(960, 2080, 1440, 3000));
        // nothing known yet
        assertFalse(HostedDisplay.otherScreen(0, 0, 1968, 2184));
        assertFalse(HostedDisplay.otherScreen(1312, 1456, 0, 0));
    }
    // -- the UI size when none was chosen by hand (ZOOM_AUTO)

    private static void assertDefault(int[] panel, int zoom, int pointsW, int pointsH) {
        HostedDisplay.Plan p = HostedDisplay.plan(HostedDisplay.AUTO, HostedDisplay.ZOOM_AUTO, true, panel);
        assertEquals(zoom, p.zoom);
        assertEquals(pointsW, p.pointsW);
        assertEquals(pointsH, p.pointsH);
        assertFalse(p.fallback());
    }

    @Test
    public void aNarrowPanelDefaultsToTheLargestSizeWithAnIphonesWidth() {
        // the Nothing Phone (3a) Pro (#976): 100 % is 360 x 796 points, narrower than any iPhone; 85 % is 422 x 938
        assertEquals(360, HostedDisplay.plan(HostedDisplay.AUTO, 100, true, new int[] {1080, 2392}).pointsW);
        assertDefault(new int[] {1080, 2392}, 85, 422, 938);
        assertDefault(new int[] {1080, 2400}, 85, 422, 940);
        assertDefault(new int[] {1080, 2340}, 85, 422, 916);
        // the frame xnuhost is told: three pixels a point
        assertEquals(Arrays.asList("width=1266", "height=2814", "render=fast"),
                HostedDisplay.plan(HostedDisplay.AUTO, HostedDisplay.ZOOM_AUTO, true, new int[] {1080, 2392}).sets());
        // the panel can be given either way round
        assertDefault(HostedDisplay.upright(2392, 1080), 85, 422, 938);
    }

    @Test
    public void aPanelThatHasEnoughAt100PercentStaysAt100() {
        assertDefault(S25_ULTRA, 100, 480, 1040);
        assertDefault(new int[] {1264, 2780}, 100, 420, 926);
        assertDefault(new int[] {1280, 2772}, 100, 426, 924);
        assertDefault(FOLD_INNER, 100, 656, 728);
        // 125 % would also give 384 on 1440, but the default never goes above 100 %
        assertEquals(HostedDisplay.plan(HostedDisplay.AUTO, 100, false, S25_ULTRA).frameW(),
                HostedDisplay.plan(HostedDisplay.AUTO, HostedDisplay.ZOOM_AUTO, false, S25_ULTRA).frameW());
    }

    @Test
    public void aSizeChosenByHandIsKept() {
        HostedDisplay.Plan hundred = HostedDisplay.plan(HostedDisplay.AUTO, 100, true, new int[] {1080, 2392});
        assertEquals(100, hundred.zoom);
        assertEquals(360, hundred.pointsW);
        assertEquals(75, HostedDisplay.plan(HostedDisplay.AUTO, 75, true, new int[] {1080, 2392}).zoom);
        assertEquals(125, HostedDisplay.plan(HostedDisplay.AUTO, 125, true, S25_ULTRA).zoom);
    }

    @Test
    public void aStoredSizeThatIsNoLongerOfferedBehavesAsBefore() {
        // clampZoom takes it to the nearest offered one, and it counts as chosen (it is not ZOOM_AUTO)
        assertEquals(85, HostedDisplay.clampZoom(90));
        assertEquals(85, HostedDisplay.plan(HostedDisplay.AUTO, HostedDisplay.clampZoom(90), true, new int[] {1080, 2392}).zoom);
        assertEquals(100, HostedDisplay.plan(HostedDisplay.AUTO, HostedDisplay.clampZoom(97), true, new int[] {1080, 2392}).zoom);
        assertEquals(125, HostedDisplay.clampZoom(150));
    }

    @Test
    public void theDefaultAndTheTooFewPointsRuleAgree() {
        // every default is usable as it is: the rule that takes a chosen size back to 100 % never fires on it
        int[][] panels = {{1080, 2392}, {1080, 2400}, {1080, 2340}, {1440, 3120}, {1264, 2780}, {1280, 2772}, {1000, 2000}, {960, 1440}, {1968, 2184}};
        for (int[] panel : panels) {
            int z = HostedDisplay.defaultZoom(panel);
            assertTrue(HostedDisplay.usable(panel, z));
            assertEquals(z, HostedDisplay.plan(HostedDisplay.AUTO, HostedDisplay.ZOOM_AUTO, true, panel).zoom);
        }
        // no offered size reaches 375 points here (too small for iOS at all, plan then uses 1440 x 3120): today's 100 %
        assertEquals(100, HostedDisplay.defaultZoom(new int[] {720, 1600}));
        // a chosen size that leaves too few points is still taken back to 100 %
        assertEquals(100, HostedDisplay.plan(HostedDisplay.AUTO, 125, true, new int[] {1000, 1500}).zoom);
    }

    @Test
    public void theMenuShowsTheSizeThatIsUsed() {
        assertEquals("Display: automatic, UI 85 %…", HostedDisplay.menuItem(HostedDisplay.AUTO,
                HostedDisplay.plan(HostedDisplay.AUTO, HostedDisplay.ZOOM_AUTO, true, new int[] {1080, 2392}).zoom, true));
    }
}
