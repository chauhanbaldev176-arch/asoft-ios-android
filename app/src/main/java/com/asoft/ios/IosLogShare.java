package com.asoft.ios;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * "Share iOS's log": the screens' side of HostedIosLog. It asks first (what the file is, that iOS 27 must be off, that the log can
 * hold names), reads iOS 27's last boot from the Data store in a thread while a dialog with Cancel is up, and hands the .zip to
 * Android's share sheet through ShareProvider. Nothing is sent by the app itself, and the store is only read.
 */
final class IosLogShare {
    private IosLogShare() {}

    /** The menu's and the log list's title. */
    static final String TITLE = "Share iOS 27's own log";

    /** The reader's file in the native library folder. */
    static File reader(Context c) {
        return new File(c.getApplicationInfo().nativeLibraryDir, HostedIosLog.READER);
    }

    /** Whether the entry is worth showing: a store is there and this build carries the reader. */
    static boolean offered(Context c) {
        return reader(c).isFile() && HostedData.store(HostedRun.data(HostedRun.root(c))).isFile();
    }

    /** Why the log cannot be read now (HostedIosLog.refusal); null when it can. Reads /proc: not on the UI thread. */
    static String refusal(Context c) {
        File store = HostedData.store(HostedRun.data(HostedRun.root(c)));
        boolean running = HostedService.running() || HostedService.guestAlive(c) || Guest.running() || Guest.setupOwns()
                || SetupService.busy();
        return HostedIosLog.refusal(reader(c).isFile(), store.isFile(), running, store.canRead());
    }

    /** The question, then the reading. */
    static void ask(Activity a) {
        new Thread(() -> {
            String no = refusal(a);
            a.runOnUiThread(() -> {
                if (a.isFinishing() || a.isDestroyed()) {
                    return;
                }
                if (no != null) {
                    Toast.makeText(a, no, Toast.LENGTH_LONG).show();
                    return;
                }
                new AlertDialog.Builder(a)
                        .setTitle(TITLE)
                        .setMessage("This reads the log iOS 27 kept during its last start from the iPhone's data and makes one .zip you can "
                                + "attach to a GitHub issue. iOS 27 must be off, and it stays off while this runs. The data is only read, "
                                + "never changed.\n\nThe log can hold the names of apps, Wi-Fi networks and accounts of this iPhone: "
                                + "look at it before you post it in public.")
                        .setPositiveButton("Read it", (d, w) -> read(a))
                        .setNegativeButton("Cancel", null)
                        .show();
            });
        }, "ioslog-ask").start();
    }

    private static void read(Activity a) {
        final Context app = a.getApplicationContext();
        final boolean[] cancelled = {false};
        final Process[] running = {null};
        AlertDialog wait = new AlertDialog.Builder(a)
                .setTitle(TITLE)
                .setMessage("Reading iOS 27's log from the iPhone's data… This can take a minute or two.")
                .setCancelable(false)
                .setNegativeButton("Cancel", (d, w) -> {
                    synchronized (cancelled) {
                        cancelled[0] = true;
                        if (running[0] != null) {
                            running[0].destroyForcibly();
                        }
                    }
                })
                .show();
        new Thread(() -> {
            String error = null;
            HostedIosLog.Result r = null;
            // checked again here: a start since the question (an adb-driven one, say) would have iOS writing under the reader
            String no = refusal(app);
            if (no != null) {
                error = no;
            } else {
                File d = ShareProvider.dir(app);
                File[] old = d.listFiles();
                if (old != null) {
                    for (File f : old) {
                        f.delete();
                    }
                }
                File zip = new File(d, HostedIosLog.zipName(new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date())));
                try {
                    if (!d.isDirectory() && !d.mkdirs()) {
                        throw new IOException("cannot make " + d);
                    }
                    r = HostedIosLog.read(reader(app), HostedData.store(HostedRun.data(HostedRun.root(app))),
                            new File(app.getCacheDir(), "ioslog"), zip, "ASoftware iOS " + CrashReport.appVersion(app),
                            new HostedIosLog.Handle() {
                                @Override
                                public void set(Process p) {
                                    synchronized (cancelled) {
                                        running[0] = p;
                                        if (cancelled[0]) {
                                            p.destroyForcibly();
                                        }
                                    }
                                }

                                @Override
                                public boolean cancelled() {
                                    synchronized (cancelled) {
                                        return cancelled[0];
                                    }
                                }
                            });
                    AppLog.note(app, "ioslog: " + r.line());
                } catch (IOException e) {
                    zip.delete();
                    error = "cancelled".equals(e.getMessage()) ? "" : "The log could not be read: " + e.getMessage();
                    AppLog.note(app, "ioslog: " + e.getMessage());
                }
            }
            final String text = error;
            final HostedIosLog.Result done = r;
            a.runOnUiThread(() -> {
                wait.dismiss();
                if (a.isFinishing() || a.isDestroyed()) {
                    return;
                }
                if (done == null) {
                    if (text != null && !text.isEmpty()) {
                        new AlertDialog.Builder(a).setTitle(TITLE).setMessage(text).setPositiveButton("OK", null).show();
                    }
                    return;
                }
                share(a, done);
            });
        }, "ioslog-read").start();
    }

    private static void share(Activity a, HostedIosLog.Result r) {
        Uri u = ShareProvider.uri(a, r.zip);
        Intent send = new Intent(Intent.ACTION_SEND).setType("application/zip")
                .putExtra(Intent.EXTRA_SUBJECT, "ASoftware iOS: iOS 27's log")
                .putExtra(Intent.EXTRA_TEXT, r.line())
                .putExtra(Intent.EXTRA_STREAM, u)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(r.zip.getName(), u));
        a.startActivity(Intent.createChooser(send, "Share iOS 27's log"));
    }
}
