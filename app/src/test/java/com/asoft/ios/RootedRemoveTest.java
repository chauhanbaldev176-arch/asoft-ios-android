package com.asoft.ios;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

public class RootedRemoveTest {
    @Test
    public void menuEntryWhenARootedCopyMayBeThere() {
        assertFalse(RootedRemove.menuEntry(false, 0, false));
        assertTrue(RootedRemove.menuEntry(true, 0, false));
        assertTrue(RootedRemove.menuEntry(false, 1700000000L, false));
        assertTrue(RootedRemove.menuEntry(false, 0, true));
    }

    @Test
    public void theKeptModeFallsBackToWithoutRoot() {
        assertEquals(StartChoice.Mode.ROOTLESS, RootedRemove.modeAfter(StartChoice.Mode.ROOTED));
        assertEquals(StartChoice.Mode.ROOTLESS, RootedRemove.modeAfter(StartChoice.Mode.ROOTLESS));
        assertEquals(StartChoice.Mode.UNSET, RootedRemove.modeAfter(StartChoice.Mode.UNSET));
        // the word that is kept reads back as that mode
        assertEquals(StartChoice.Mode.ROOTLESS, StartChoice.Mode.of(RootedRemove.modeAfter(StartChoice.Mode.ROOTED).word));
    }

    @Test
    public void freedBytesFromTheAnswersRow() {
        assertEquals(123456L, RootedRemove.freedBytes(Arrays.asList("stage removed 123456")));
        assertEquals(0L, RootedRemove.freedBytes(Arrays.asList("stage removed 0")));
        assertEquals(-1L, RootedRemove.freedBytes(Arrays.asList("stage removed unknown")));
        assertEquals(-1L, RootedRemove.freedBytes(Arrays.asList("stage none")));
        assertEquals(-1L, RootedRemove.freedBytes(Collections.<String>emptyList()));
        assertEquals(-1L, RootedRemove.freedBytes(Arrays.asList("stage removed 12x")));
        assertEquals(-1L, RootedRemove.freedBytes(Arrays.asList("stage removed 1234567890123456")));
        assertEquals(5L, RootedRemove.freedBytes(Arrays.asList("session none never", "stage removed 5")));
    }

    @Test
    public void theResultLineSaysWhatHappened() {
        assertEquals("The rooted copy was removed (5 MB freed). iOS 27 starts without root from now on.",
                RootedRemove.result(Arrays.asList("stage removed 5000000")));
        assertEquals("The rooted copy was removed (1.5 GB freed). iOS 27 starts without root from now on.",
                RootedRemove.result(Arrays.asList("stage removed 1500000000")));
        assertEquals("The rooted copy was removed. iOS 27 starts without root from now on.",
                RootedRemove.result(Arrays.asList("stage removed unknown")));
        assertTrue(RootedRemove.wasNone(Arrays.asList("stage none")));
        assertEquals("There was no rooted copy on this phone. iOS 27 starts without root from now on.",
                RootedRemove.result(Arrays.asList("stage none")));
    }

    @Test
    public void thePanelsNoteOnlyWhenTheCopyIsKnown() {
        assertEquals("", RootedRemove.panelExtra(false));
        assertEquals(RootedRemove.PANEL_NOTE, RootedRemove.panelExtra(true));
        assertTrue(RootedRemove.PANEL_NOTE.contains("rooted screen"));
    }

    @Test
    public void theQuestionSaysWhatGoesAndWhatStays() {
        String t = RootedRemove.TEXT;
        assertTrue(t.contains("runtime"));
        assertTrue(t.contains("logs of rooted sessions"));
        assertTrue(t.contains(RootedLauncher.STAGE));
        assertTrue(t.contains("iOS 27's files and the iPhone's data"));
        assertTrue(t.contains("without root"));
        assertTrue(RootedRemove.MENU_ITEM.endsWith("…"));
    }
}
