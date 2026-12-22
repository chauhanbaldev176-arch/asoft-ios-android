package com.asoft.ios;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.view.Display;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * iOS 27's display, as the user sets it (HostedDisplayActivity) and as a start hands it to xnuhost: the size of the screen iOS draws for, the
 * size of its interface on it, and (HostedPrefs.renderFast) how many pixels it draws.
 *
 * xnuhost fixes the guest's frame when it starts and cannot change it while iOS runs. Without root it cannot read the
 * phone's panel either (only its takeover mode's helper reports one), so without a width and a height it draws for
 * 1440 x 3120, the S24 Ultra's, and the screen letterboxes that frame (xhd_fit). On a phone of another shape, and
 * above all on a foldable's inner screen, that leaves iOS in a strip. So the app reads the screen itself and passes it:
 *
 *   the size      "auto" (the screen the start was asked on: on a foldable the inner or the cover screen, whichever
 *                 the app is on at that moment), or a fixed "WIDTHxHEIGHT" in the panel's pixels;
 *   the UI size   how large iOS's interface is on that screen. An iPhone draws three pixels a point; 100 % keeps that,
 *                 a smaller value gives iOS more points on the same screen (everything smaller, more of it), a larger
 *                 one fewer;
 *   the quality   full (three pixels a point where the screen has them) or fast (two).
 *
 * All three become the two settings xnuhost already has and both of its proven paths, nothing new on its side:
 * width= and height= are the frame at three pixels a point, and render=fast has it draw two thirds of that at @2x,
 * the same points. The screen takes the frame's size from xnuhost's hello and scales it to the view, so a frame that
 * is not the panel's own size (a UI size other than 100 %) still fills the screen.
 *
 * Pure numbers and text but for {@link #panel}; unit-tested (HostedDisplayTest).
 */
final class HostedDisplay {
    private HostedDisplay() {}

    /** The size setting's automatic value; any other is "WIDTHxHEIGHT". */
    static final String AUTO = "auto";

    /** The frame xnuhost assumes when it is told none (XH_PANEL_WIDTH and XH_PANEL_HEIGHT), and what every run drew before this setting. */
    static final int CLASSIC_W = 1440, CLASSIC_H = 3120;

    /** A panel side this takes, in pixels (xnuhost's own port file takes 240 to 8000). */
    static final int MIN_SIDE = 240, MAX_SIDE = 8000;

    /**
     * The fewest points iOS is given: 320 x 480 is the smallest screen an iPhone ever had, and UIKit's phone layouts
     * are not made for less.
     */
    static final int MIN_POINTS_W = 320, MIN_POINTS_H = 480;

    /** The UI sizes offered, in percent of an iPhone's three pixels a point, largest first. */
    static final int[] ZOOMS = {125, 100, 85, 75, 67};
    static final int DEFAULT_ZOOM = 100;

    /** The UI size setting's value for "never chosen by hand": the start picks one for the screen (defaultZoom). */
    static final int ZOOM_AUTO = 0;

    /**
     * The fewest points of width iOS is given by default: 375 is the narrowest iPhone (the SE and the mini). Narrower, and
     * iOS takes the old home-button status bar layout (no time), as layouts come from a table of known iPhone sizes.
     */
    static final int DEFAULT_MIN_POINTS_W = 375;

    /** The nearest offered UI size (a stored value this version no longer offers, or none). */
    static int clampZoom(int percent) {
        if (percent <= 0) {
            return DEFAULT_ZOOM;
        }
        int best = DEFAULT_ZOOM;
        for (int z : ZOOMS) {
            if (Math.abs(z - percent) < Math.abs(best - percent)) {
                best = z;
            }
        }
        return best;
    }

    /**
     * The UI size as an exact fraction {numerator, denominator}: 67 is two thirds, where two pixels a point are the
     * panel's own pixels, so that size is drawn without any scaling.
     */
    private static int[] fraction(int zoom) {
        switch (zoom) {
            case 125: return new int[] {5, 4};
            case 85: return new int[] {17, 20};
            case 75: return new int[] {3, 4};
            case 67: return new int[] {2, 3};
            default: return new int[] {1, 1};
        }
    }

    /** "WIDTHxHEIGHT" as {width, height}, upright (the screen is held upright: HostedScreenActivity is portrait); null when it is not one. */
    static int[] parseSize(String s) {
        if (s == null) {
            return null;
        }
        String[] parts = s.trim().toLowerCase(Locale.ROOT).split("\\s*[x×*, ]\\s*");
        if (parts.length != 2) {
            return null;
        }
        try {
            return upright(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** {width, height} with the shorter side as the width, or null when a side is outside what this takes. */
    static int[] upright(int w, int h) {
        if (w < MIN_SIDE || h < MIN_SIDE || w > MAX_SIDE || h > MAX_SIDE) {
            return null;
        }
        return w <= h ? new int[] {w, h} : new int[] {h, w};
    }

    /** The setting's text of a size. */
    static String sizeText(int w, int h) {
        return w + "x" + h;
    }

    /** A stored size setting as this version takes it: "auto", or a size that parses; anything else is "auto". */
    static String cleanSize(String setting) {
        int[] s = AUTO.equals(setting) ? null : parseSize(setting);
        return s == null ? AUTO : sizeText(s[0], s[1]);
    }

    /** The points of @panel at @zoom, each side rounded down to an even number (the frame's sides are then even at @2x and at @3x). */
    private static int[] points(int[] panel, int zoom) {
        int[] f = fraction(zoom);
        int w = (int) ((long) panel[0] * f[1] / (3L * f[0])), h = (int) ((long) panel[1] * f[1] / (3L * f[0]));
        return new int[] {w & ~1, h & ~1};
    }

    private static boolean enough(int[] points) {
        return points[0] >= MIN_POINTS_W && points[1] >= MIN_POINTS_H;
    }

    /**
     * The UI size used when none was chosen by hand: 100 % where that gives iOS at least 375 points of width on @panel
     * ({width, height} in pixels, upright); otherwise the largest offered size under 100 % that does. 100 % again where
     * no offered size reaches it (today's behaviour).
     */
    static int defaultZoom(int[] panel) {
        if (points(panel, DEFAULT_ZOOM)[0] >= DEFAULT_MIN_POINTS_W) {
            return DEFAULT_ZOOM;
        }
        for (int z : ZOOMS) {
            if (z >= DEFAULT_ZOOM) {
                continue;
            }
            int[] p = points(panel, z);
            if (p[0] >= DEFAULT_MIN_POINTS_W && enough(p)) {
                return z;
            }
        }
        return DEFAULT_ZOOM;
    }

    /** The points iOS has on @panel ({width, height} in pixels) at the UI size @zoom. */
    static int[] pointsAt(int[] panel, int zoom) {
        return points(panel, clampZoom(zoom));
    }

    /** True when the UI size @zoom leaves iOS enough points on @panel: a start uses it as it is (plan takes any other back to 100 %). */
    static boolean usable(int[] panel, int zoom) {
        return enough(points(panel, clampZoom(zoom)));
    }

    /** What a start draws. */
    static final class Plan {
        /** The screen iOS is drawn for, in its pixels. */
        final int panelW, panelH;
        /** What iOS has: its points. */
        final int pointsW, pointsH;
        /** Pixels a point: 3 or 2. */
        final int scale;
        /** The UI size in use (the asked one, or 100 where the asked one left iOS too few points). */
        final int zoom;
        /** Where the panel's size came from: "this screen", "the chosen size", or why neither was used. */
        final String source;

        Plan(int panelW, int panelH, int pointsW, int pointsH, int scale, int zoom, String source) {
            this.panelW = panelW;
            this.panelH = panelH;
            this.pointsW = pointsW;
            this.pointsH = pointsH;
            this.scale = scale;
            this.zoom = zoom;
            this.source = source;
        }

        /** The frame xnuhost makes and iOS draws, in pixels. */
        int frameW() {
            return pointsW * scale;
        }

        int frameH() {
            return pointsH * scale;
        }

        /**
         * xnuhost's settings (HostedRun.command's extraSets): the frame at three pixels a point, and render=fast for
         * two. Never scale=: @2x is reached the way every fast run has reached it, and @3x with the text fixups
         * xnuhost adds on its own.
         */
        List<String> sets() {
            List<String> sets = new ArrayList<>();
            sets.add("width=" + pointsW * 3);
            sets.add("height=" + pointsH * 3);
            if (scale == 2) {
                sets.add("render=fast");
            }
            return sets;
        }

        /** One line for the run's record. */
        String note() {
            return String.format(Locale.ROOT, "display: %s %dx%d, UI size %d %%: iOS draws %dx%d at @%dx (%dx%d points)",
                    source, panelW, panelH, zoom, frameW(), frameH(), scale, pointsW, pointsH);
        }

        /** True when neither the chosen size nor the screen could be used and the plan is for 1440 x 3120 instead (@source says why). */
        boolean fallback() {
            return source.endsWith(", so");
        }
    }

    /**
     * What a start draws for the setting @size ("auto" or "WIDTHxHEIGHT"), the UI size @zoom, the quality @fast, and
     * the screen the start was asked on (@screen: {width, height} in pixels, null when it could not be read).
     *
     * The panel: the chosen size; on "auto" the screen; and 1440 x 3120, as before this setting, when there is neither
     * or when even at 100 % it would leave iOS fewer than 320 x 480 points (a flip phone's cover screen). A UI size
     * that leaves too few points on a panel that has enough at 100 % is taken back to 100 %. @zoom ZOOM_AUTO (never
     * chosen) takes defaultZoom of the panel.
     *
     * The pixels a point: fast is two. Full is three where the frame then fits the panel's own pixels (every UI size
     * from 100 % up); below 100 % three would draw more pixels than the screen shows, so full is two there as well.
     */
    static Plan plan(String size, int zoom, boolean fast, int[] screen) {
        int[] panel = null;
        String source;
        int[] chosen = AUTO.equals(size) ? null : parseSize(size);
        int[] seen = screen == null ? null : upright(screen[0], screen[1]);
        if (chosen != null) {
            panel = chosen;
            source = "the chosen size";
        } else if (seen != null) {
            panel = seen;
            source = "this screen";
        } else {
            source = "no screen was read, so";
        }
        if (panel != null && !enough(points(panel, DEFAULT_ZOOM))) {
            source = sizeText(panel[0], panel[1]) + " is too small for iOS, so";
            panel = null;
        }
        if (panel == null) {
            panel = new int[] {CLASSIC_W, CLASSIC_H};
        }
        int z = zoom <= ZOOM_AUTO ? defaultZoom(panel) : clampZoom(zoom);
        int[] points = points(panel, z);
        if (!enough(points)) {
            z = DEFAULT_ZOOM;
            points = points(panel, z);
        }
        int scale = !fast && points[0] * 3 <= panel[0] && points[1] * 3 <= panel[1] ? 3 : 2;
        return new Plan(panel[0], panel[1], points[0], points[1], scale, z, source);
    }

    // -- what the setting's page (HostedDisplayActivity) and the menu call things

    /** The fewest pixels a typed size may have: 320 x 480 points at three pixels a point. */
    static final int TYPED_MIN_W = MIN_POINTS_W * 3, TYPED_MIN_H = MIN_POINTS_H * 3;

    static final String TYPED_HINT = "In pixels, from " + TYPED_MIN_W + " × " + TYPED_MIN_H + " up to " + MAX_SIDE + " a side.",
            TYPED_TOO_SMALL = "Too small for iOS 27. The short side needs at least " + TYPED_MIN_W + " pixels, the long side "
                    + TYPED_MIN_H + ".",
            TYPED_TOO_LARGE = "Too large. A side can have " + MAX_SIDE + " pixels at most.";

    private static int number(String s) {
        try {
            return s == null ? -1 : Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** What is wrong with a size typed as two numbers (TYPED_TOO_LARGE, TYPED_TOO_SMALL), null when it can be used. */
    static String typedError(String width, String height) {
        int w = number(width), h = number(height);
        if (w > MAX_SIDE || h > MAX_SIDE) {
            return TYPED_TOO_LARGE;
        }
        return typedSize(width, height) == null ? TYPED_TOO_SMALL : null;
    }

    /** A size typed as two numbers, upright, or null when it cannot be used (typedError says why). */
    static int[] typedSize(String width, String height) {
        int w = number(width), h = number(height);
        int[] s = w < 0 || h < 0 ? null : upright(w, h);
        return s == null || s[0] < TYPED_MIN_W || s[1] < TYPED_MIN_H ? null : s;
    }

    /** A size as people read it: "1968 × 2184"; the setting's own text when it is none. */
    static String sizeName(String size) {
        int[] s = parseSize(size);
        return s == null ? String.valueOf(size) : s[0] + " × " + s[1];
    }

    /** A UI size's name. */
    static String zoomName(int zoom) {
        switch (clampZoom(zoom)) {
            case 125: return "Larger";
            case 85: return "A little smaller";
            case 75: return "Smaller";
            case 67: return "Smallest";
            default: return "Default";
        }
    }

    /**
     * The points from which iOS's apps were seen to lay themselves out in two columns (Settings, on a Z Fold 7's inner
     * screen at 75 %: 874 x 970 points; at 100 %, 656 x 728, it kept one).
     */
    static final int TWO_COLUMN_POINTS_W = 874;

    private static String each(Plan p) {
        return p.scale == 3 ? "three" : "two";
    }

    /** Why a plan is for 1440 x 3120 (Plan.fallback), without a full stop. */
    static String fallbackLine(Plan p) {
        int[] small = parseSize(p.source.split(" ")[0]);
        return (small == null ? "This screen could not be read" : small[0] + " × " + small[1] + " is too small for iOS 27")
                + ", so " + CLASSIC_W + " × " + CLASSIC_H + " is used";
    }

    /** The short line under the points of the next start (the page's bar on a narrow screen); with Plan.fallback, fallbackLine. */
    static String shortDetail(Plan p, String size) {
        if (p.fallback()) {
            return fallbackLine(p);
        }
        return "Drawn as " + p.frameW() + " × " + p.frameH() + " pixels for "
                + (AUTO.equals(cleanSize(size)) ? "this screen" : p.panelW + " × " + p.panelH);
    }

    /** The same in full sentences (the page's card on a wide screen); with Plan.fallback, fallbackLine follows it. */
    static String longDetail(Plan p, String size, int[] screen) {
        String draws = "iOS 27 draws " + p.frameW() + " × " + p.frameH() + " pixels, " + each(p) + " for each point, for ";
        if (p.fallback()) {
            return draws + p.panelW + " × " + p.panelH + ".";
        }
        if (AUTO.equals(cleanSize(size))) {
            return draws + "this screen (" + p.panelW + " × " + p.panelH + ").";
        }
        int[] seen = screen == null ? null : upright(screen[0], screen[1]);
        return draws + "the size you set (" + p.panelW + " × " + p.panelH + ")."
                + (seen != null && (seen[0] != p.panelW || seen[1] != p.panelH) ? " It is shown as large as it fits on this screen." : "");
    }

    /** What the page calls the quality's full: a switch that is off for fast. */
    static final String SHARPER = "Sharper picture";

    /**
     * The menu's line: what differs from the usual, so "automatic" alone as long as nothing does. The sharper picture
     * only where it is one (a UI size under 100 % is always two pixels a point).
     */
    static String menuItem(String size, int zoom, boolean fast) {
        int z = clampZoom(zoom);
        return "Display: " + (AUTO.equals(cleanSize(size)) ? "automatic" : sizeName(cleanSize(size)))
                + (z == DEFAULT_ZOOM ? "" : ", UI " + z + " %") + (fast || z < DEFAULT_ZOOM ? "" : ", sharper") + "…";
    }

    /**
     * True when the frame iOS was started with fills well under the view it is shown in: the phone was folded or
     * unfolded since the start (or the size was set for another screen), and iOS sits in a strip. Less than three
     * quarters of the view's area; the few percent a status bar's cutout or an odd rounding costs are not that.
     */
    static boolean otherScreen(int frameW, int frameH, int viewW, int viewH) {
        if (frameW <= 0 || frameH <= 0 || viewW <= 0 || viewH <= 0) {
            return false;
        }
        // the frame fitted into the view keeps its shape: the share of the view it covers is the smaller of the two ratios' quotient
        double frame = (double) frameW / frameH, view = (double) viewW / viewH;
        double share = frame < view ? frame / view : view / frame;
        return share < 0.75;
    }

    // -- the phone's screen (not unit-tested: Android's)

    /**
     * The pixels of the screen @c is shown on, upright: the display's current mode, so on a foldable the inner or the
     * cover panel, whichever shows the app now. For a context that is on no display (a service), the default display.
     * Null when Android tells none.
     */
    static int[] panel(Context c) {
        try {
            Display d = null;
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    d = c.getDisplay();
                } catch (UnsupportedOperationException e) {
                    // not a visual context
                }
            }
            if (d == null) {
                d = c.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            }
            if (d == null) {
                return null;
            }
            Display.Mode m = d.getMode();
            return upright(m.getPhysicalWidth(), m.getPhysicalHeight());
        } catch (RuntimeException e) {
            return null;
        }
    }
}
