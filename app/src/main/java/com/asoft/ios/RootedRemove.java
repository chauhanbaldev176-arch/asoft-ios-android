package com.asoft.ios;

import java.util.List;

/**
 * Removing the rooted copy: the stage root keeps in /data/adb/asoft-ios (the root script's {@code remove}). The texts and
 * the decisions are here, free of Android, so that a JVM test can check them (RootedRemoveTest); the job is RootedJob's,
 * the question is RootedActivity's. The stage holds the runtime root runs iOS 27 from, this build's scripts, root's lists
 * of the image set and the logs of rooted sessions. It holds no iOS 27 files and no iPhone data: the image set and the
 * Data store are in the app's own folder (files/hosted27, as HostedRun names it), which the mode without root uses too,
 * and root only binds them while a session runs. So they stay.
 */
final class RootedRemove {
    private RootedRemove() {
    }

    static final String MENU_ITEM = "Remove the rooted copy…";
    static final String TITLE = "Remove the rooted copy?";
    static final String YES = "Remove";
    static final String KEEP = "Keep";
    static final String BUSY = "Removing the rooted copy…";

    static final String TEXT = "This deletes what root keeps for the rooted mode in /data/adb/asoft-ios: the runtime it runs "
            + "iOS 27 from, its scripts and lists, and the logs of rooted sessions. It asks for root now, and it will not run "
            + "while a rooted session is open.\n\n"
            + "It stays: iOS 27's files and the iPhone's data. They are in this app's own folder, which the mode without root "
            + "uses too, not in the rooted copy.\n\n"
            + "From now on Start runs iOS 27 without root. To use the rooted mode again, switch to it and press Set up: that "
            + "makes the copy again and lists the image set for root again, which takes a few minutes.";

    /** Said on iOS 27's panel when the rooted copy is known to be there: it is not what Remove from this phone deletes. */
    static final String PANEL_NOTE = "The rooted copy is separate and stays: it is removed from the rooted screen's ⋯ menu.";

    /** The text of the panel's question: the Remove dialog's own, then the note when a rooted copy is recorded. */
    static String panelExtra(boolean stageKnown) {
        return stageKnown ? PANEL_NOTE : "";
    }

    /**
     * The rooted screen's menu has the entry when a rooted copy may be there: root was allowed once, a rooted session was
     * started, or the app recorded the copy (RootedPrefs.stageKnown). The app cannot see the stage without root.
     */
    static boolean menuEntry(boolean grantedBefore, long lastStartAt, boolean stageKnown) {
        return grantedBefore || lastStartAt > 0 || stageKnown;
    }

    /** The start mode kept after the copy is gone: a Start in the rooted mode would lead into a missing stage. */
    static StartChoice.Mode modeAfter(StartChoice.Mode kept) {
        return kept == StartChoice.Mode.ROOTED ? StartChoice.Mode.ROOTLESS : kept;
    }

    /** The bytes of the answer's {@code stage removed <n>} row; -1 when there is none or the size was not known. */
    static long freedBytes(List<String> results) {
        for (String r : results) {
            if (r.startsWith("stage removed ")) {
                String n = r.substring("stage removed ".length()).trim();
                if (!n.isEmpty() && n.length() <= 15 && n.chars().allMatch(c -> c >= '0' && c <= '9')) {
                    return Long.parseLong(n);
                }
            }
        }
        return -1;
    }

    /** True when the answer said there was no stage at all. */
    static boolean wasNone(List<String> results) {
        return results.contains("stage none");
    }

    /** What the screen says when the job is done. */
    static String result(List<String> results) {
        if (wasNone(results)) {
            return "There was no rooted copy on this phone. iOS 27 starts without root from now on.";
        }
        long freed = freedBytes(results);
        return "The rooted copy was removed" + (freed >= 0 ? " (" + HostedData.size(freed) + " freed)" : "")
                + ". iOS 27 starts without root from now on.";
    }
}
