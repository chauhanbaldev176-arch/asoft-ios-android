package com.asoft.ios;

/**
 * The gestures the bar's buttons make for iOS 27 out of touches (HostedTouch): iOS 27 has no Home button, its Home is the
 * swipe up from the bottom edge, so the bar's Home draws that swipe. Pure numbers, unit-tested (HostedInputLinkTest).
 */
final class HostedGesture {
    private HostedGesture() {}

    /**
     * Points of a swipe and the time between two of them: 58 steps of 5 ms, a flick of about 285 ms, the pace of the
     * swipe `input swipe` makes (300 ms), which iOS took as its Home gesture on the S25 (a 208 ms flick of 14 steps did not).
     * As dense as a finger's samples: 20 steps of 15 ms were enough on the S25's 960 x 2080 frame, but on a Z Fold 7's
     * inner screen (1312 x 1456 and 1748 x 1940, 2026-12-10) iOS ignored that swipe five times out of five, in an app
     * and on the lock screen, while `input swipe` along the same path, which sends 67 samples in the same 285 ms, went
     * Home. With 58 steps the button went Home three times out of three from Settings on that screen (1968 x 2184);
     * in the first seconds after an app's first launch iOS missed it once and opened the app switcher once.
     */
    static final int STEPS = 58;
    static final long STEP_MS = 5;

    /**
     * The Home swipe in frame pixels, {x, y} per step, the first being where the finger goes down: in the middle of the
     * frame's width, from just inside the bottom edge (where iOS's home indicator is) up to 45 % of the height.
     */
    static int[][] homeSwipe(int width, int height) {
        int x = Math.max(0, width / 2);
        int y0 = Math.max(0, height - Math.max(8, height / 130));
        int y1 = height * 45 / 100;
        int[][] p = new int[STEPS][2];
        for (int i = 0; i < STEPS; i++) {
            p[i][0] = x;
            p[i][1] = y0 - (y0 - y1) * i / (STEPS - 1);
        }
        return p;
    }
}
