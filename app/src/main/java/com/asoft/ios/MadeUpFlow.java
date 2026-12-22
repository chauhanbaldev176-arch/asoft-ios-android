package com.asoft.ios;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.view.Display;

import java.util.List;

/**
 * The rooted mode on a phone that has no port, as the screens start it (the decisions and the words are MadePort's and
 * MadeUp's, which a JVM test checks): say plainly what is known and ask; read the flags file on GitHub (a stop for made-up
 * ports ends it here); ask for root; read the phone's hard floors (the engine's own check, and the GPU through root; the same
 * evaluation the port request uses, PortRequest.floors); a phone that fails or cannot show one gets the named floors and no
 * port; any other gets the port made up from the phone's own model, chip and display, kept by the app, and the caller goes on
 * as it does for any port. Nothing is sent and nothing is changed on the phone. Not tested without a phone.
 */
final class MadeUpFlow {
    private MadeUpFlow() {
    }

    private static int versionCode(Context c) {
        try {
            return (int) c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode();
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return 1;
        }
    }

    /** Makes the made-up port the person accepted before available again after the app was started anew; call before the port is read. */
    static void restore(Context c) {
        if (RootedDevice.mayMakeUp(RootedDevice.here())) {
            MadeUp.restore(new RootedPrefs(c).madeUp(), versionCode(c), RootedDevice.here());
        }
    }

    /** The phone's real display: its physical size and the highest refresh rate of its modes. */
    static MadePort.Panel panelOf(Context c) {
        DisplayManager dm = (DisplayManager) c.getSystemService(Context.DISPLAY_SERVICE);
        Display d = dm == null ? null : dm.getDisplay(Display.DEFAULT_DISPLAY);
        if (d == null) {
            return null;
        }
        Display.Mode now = d.getMode();
        Display.Mode[] modes = d.getSupportedModes();
        float[] rates = new float[modes.length];
        for (int i = 0; i < modes.length; i++) {
            rates[i] = modes[i].getRefreshRate();
        }
        return MadePort.panel(now.getPhysicalWidth(), now.getPhysicalHeight(), rates);
    }

    private static boolean gone(Activity a) {
        return a.isFinishing() || a.isDestroyed();
    }

    /**
     * On the rooted screen of a phone with no port: what the engine's own check says without root (no question is asked of
     * anyone). A floor it fails is remembered (the screen then names it and offers nothing); @done runs on the UI thread.
     */
    static void quietCheck(Activity a, Runnable done) {
        new Thread(() -> {
            String names = null;
            try {
                names = MadePort.failedNames(MadePort.floorsOf(HostedDevice.selftest(a), null));
            } catch (RuntimeException e) {
                // not read: root decides
            }
            final String failed = names;
            a.runOnUiThread(() -> {
                if (failed != null && !failed.isEmpty()) {
                    MadeUp.refuse(RootedDevice.here(), failed);
                }
                if (!gone(a)) {
                    done.run();
                }
            });
        }, "madeup-quick-check").start();
    }

    /**
     * The first question. "Check this phone" goes on (@accepted runs, on the UI thread, once a made-up port is kept; @refused
     * gets the text when the phone cannot have one); @withoutRoot, when not null, is the other button's way (the start without
     * root); the neutral button is the port request.
     */
    static void offer(Activity a, Runnable accepted, Runnable withoutRoot, java.util.function.Consumer<String> refused) {
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle(MadePort.OFFER_TITLE).setMessage(MadePort.OFFER_TEXT)
                .setPositiveButton(MadePort.TRY_BUTTON, (d, w) -> flags(a, accepted, refused))
                .setNeutralButton(StartChoice.REQUEST_PORT, (d, w) -> PortRequestFlow.forNewPort(a));
        if (withoutRoot != null) {
            b.setNegativeButton(StartChoice.START_WITHOUT_ROOT, (d, w) -> withoutRoot.run());
        } else {
            b.setNegativeButton(StartChoice.CANCEL, null);
        }
        b.show();
    }

    private static AlertDialog waiting(Activity a, String title, String text) {
        AlertDialog d = new AlertDialog.Builder(a).setTitle(title).setMessage(text).setCancelable(false).create();
        d.setCanceledOnTouchOutside(false);
        d.show();
        return d;
    }

    /** Step 1: the project's flags file (it can stop made-up ports, all or this phone's) before root is asked for anything. */
    private static void flags(Activity a, Runnable accepted, java.util.function.Consumer<String> refused) {
        AlertDialog checking = waiting(a, StartChoice.PORT_CHECK_TITLE, StartChoice.PORT_CHECK_TEXT);
        new Thread(() -> {
            RootedDevice.Phone phone = RootedDevice.here();
            PortRemote.Flag flag = MadePort.flagFor(PortRemote.fetch(), phone.device, phone.soc);
            a.runOnUiThread(() -> {
                if (checking.isShowing()) {
                    checking.dismiss();
                }
                if (gone(a)) {
                    return;
                }
                if (flag != null && flag.block != null) {
                    refused.accept(MadePort.blockedText(flag.block));
                } else {
                    askRoot(a, accepted, refused);
                }
            });
        }, "madeup-flags").start();
    }

    /** Step 2: root, then the floors, then the port. */
    private static void askRoot(Activity a, Runnable accepted, java.util.function.Consumer<String> refused) {
        AlertDialog asking = waiting(a, StartChoice.ASKING_TITLE, StartChoice.ASKING_TEXT);
        new Thread(() -> {
            RootedGrant.Reading g = RootedGrant.ask();
            String text = null;
            String title = null;
            PortFile port = null;
            MadePort.Panel panel = null;
            if (!g.isRoot()) {
                title = PortRequest.noRootTitle();
                text = PortRequest.noRootText(g);
            } else {
                try {
                    PortProbe.Out gpu = PortRequestFlow.rootReader().run(PortProbe.COMMANDS.get("gpu"));
                    List<PortRequest.Floor> floors = MadePort.floorsOf(HostedDevice.selftest(a), gpu);
                    String refusal = MadePort.floorRefusal(floors);
                    RootedDevice.Phone phone = RootedDevice.here();
                    if (refusal != null) {
                        MadeUp.refuse(phone, MadePort.floorNames(floors));
                        text = refusal;
                    } else {
                        panel = panelOf(a);
                        MadePort.Clocks clocks = MadePort.Clocks.of(PortRequestFlow.rootReader().run(PortProbe.COMMANDS.get("nodes")));
                        MadePort.Result r = panel == null ? null : MadePort.build(phone, RootedDevice.socManufacturer(), panel, clocks);
                        if (r == null || r.port == null) {
                            text = "There is no port for this phone, and one could not be made up from it: "
                                    + (r == null ? "its display could not be read" : r.refusal) + ". Nothing was changed.";
                        } else {
                            port = r.port;
                            MadeUp.accept(phone, port);
                            new RootedPrefs(a).setMadeUp(MadeUp.encode(versionCode(a), phone, RootedDevice.socManufacturer(), panel, clocks));
                        }
                    }
                } catch (RuntimeException e) {
                    text = "The phone could not be read (" + RootedShell.oneLine(String.valueOf(e.getMessage())) + "). Nothing was changed.";
                }
            }
            final String shownText = text;
            final String shownTitle = title;
            final boolean made = port != null;
            a.runOnUiThread(() -> {
                if (asking.isShowing()) {
                    asking.dismiss();
                }
                if (gone(a)) {
                    return;
                }
                if (made) {
                    accepted.run();
                } else if (shownTitle != null) {
                    new AlertDialog.Builder(a).setTitle(shownTitle).setMessage(shownText).setPositiveButton("OK", null).show();
                } else {
                    refused.accept(shownText);
                }
            });
        }, "madeup-check").start();
    }
}
