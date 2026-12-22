package com.asoft.ios;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * iOS 27's own log (its unified log: the tracev3 files in /private/var/db/diagnostics, with /private/var/db/uuidtext, in the
 * Data store) as one file to attach to a GitHub issue. The reader is OneiOS's `ioslog` tool built for Android
 * (tools/build-ioslog.sh, libioslog.so in the native library folder): it opens run/data/data.img read-only, with its own APFS
 * reader and no mount, and writes the text of the entries of the last boot. This class makes its command line, refuses when
 * the store is not safe to read (iOS 27 runs: it writes the image), keeps the end of a text that is too long, and packs the text
 * with a note about it into a .zip small enough for GitHub (25 MB). The store is never written. The same for the mode without
 * root and the rooted one: both keep the store in the app's files (the rooted mode gives it back to the app on its return).
 * No Android classes: HostedIosLogTest runs it on a PC JVM. The screens are IosLogShare.
 */
final class HostedIosLog {
    private HostedIosLog() {}

    /** The reader, a program named like a library in the native library folder (the one place an app may execute from). */
    static final String READER = "libioslog.so";
    /** The decoded text and the note, as the zip names them. */
    static final String TEXT_ENTRY = "ios27-last-boot.txt", ABOUT_ENTRY = "about.txt";
    /** How much decoded text is kept (its end), to begin with; about a tenth of it is what the zip takes. */
    static final long TEXT_MAX = 150_000_000L;
    /** GitHub takes an attachment up to 25 MB: the zip stays below this, the text is cut shorter until it does. */
    static final long ZIP_MAX = 24_000_000L;
    /** The text is not cut below this. */
    static final long TEXT_MIN = 8_000_000L;
    /** The reader's time (a boot's log is some 10 to 200 MB of text; the PC reads 66,000 entries in under a second). */
    static final long WAIT_MIN = 20;

    /** Why the log cannot be read now (one sentence for the screen); null when it can. */
    static String refusal(boolean readerThere, boolean storeThere, boolean running, boolean readable) {
        if (!readerThere) {
            return "This build has no reader for iOS's log.";
        }
        if (!storeThere) {
            return "iOS 27 has no iPhone data yet, so there is no log.";
        }
        if (running) {
            return "Turn iOS 27 off first (Stop): the log is read from the iPhone's data, which iOS writes while it runs.";
        }
        if (!readable) {
            return "The iPhone's data file cannot be read by the app (a rooted run left it to root). Start iOS 27 once from the app, "
                    + "turn it off, and try again.";
        }
        return null;
    }

    /** The reader's command line: the last boot's entries as text into @out, read with its own APFS reader (no mount). */
    static List<String> command(File reader, File store, File out) {
        List<String> c = new ArrayList<>();
        c.add(reader.getPath());
        c.add("show");
        c.add(store.getPath());
        c.add("--apfs");
        c.add("own");
        c.add("--boot");
        c.add("last");
        c.add("-o");
        c.add(out.getPath());
        return c;
    }

    /** Where the kept part of a text of @length bytes starts when at most @max are kept: 0 when it all fits. */
    static long cutStart(long length, long max) {
        return length <= max ? 0 : length - max;
    }

    /** The cap to try after a zip of @zipBytes came out of a text cut to @cap: the cap itself when it fits, else a smaller one. */
    static long nextCap(long cap, long zipBytes) {
        if (zipBytes <= ZIP_MAX || cap <= TEXT_MIN) {
            return cap;
        }
        long scaled = (long) (cap * (double) ZIP_MAX / zipBytes * 0.9);
        return Math.max(TEXT_MIN, Math.min(scaled, cap - 1));
    }

    /**
     * Copies the end of @text, at most @max bytes, to @out, starting at a line's start (a line is never cut in the middle, so the
     * UTF-8 text stays whole), and returns how many bytes of its start were left out (0: all of it).
     */
    static long copyTail(File text, OutputStream out, long max) throws IOException {
        long length = text.length();
        long start = cutStart(length, max);
        try (RandomAccessFile in = new RandomAccessFile(text, "r")) {
            if (start > 0) {
                // the line the cut falls in is left out whole: from the byte before the cut, up to and with the next line end
                in.seek(start - 1);
                int b;
                start--;
                while ((b = in.read()) >= 0) {
                    start++;
                    if (b == '\n') {
                        break;
                    }
                }
                byte[] note = ("[the first " + start + " bytes of this boot's log (" + length + " bytes) are left out: this file keeps its end]\n")
                        .getBytes(StandardCharsets.UTF_8);
                out.write(note);
            }
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }
        return start;
    }

    /** The zip: @about (a note) and the end of @text, at most @cap bytes of it. Returns the bytes of the text left out. */
    static long zip(File text, File zip, long cap, String about) throws IOException {
        long left;
        try (ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(zip.toPath()), 1 << 16))) {
            z.setLevel(Deflater.DEFAULT_COMPRESSION);
            z.putNextEntry(new ZipEntry(ABOUT_ENTRY));
            z.write(about.getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            z.putNextEntry(new ZipEntry(TEXT_ENTRY));
            left = copyTail(text, z, cap);
            z.closeEntry();
        }
        return left;
    }

    /** The zip's note: what the file is, where it came from, what the reader said and what was left out. */
    static String about(String app, String readerSaid, long textBytes, boolean cut) {
        StringBuilder b = new StringBuilder();
        b.append("iOS 27's own log (its unified log) of its last boot, read by the ASoftware app from the iPhone's data.\n");
        b.append("App: ").append(app).append('\n');
        b.append("The text: ").append(TEXT_ENTRY).append(", ").append(textBytes).append(" bytes as the reader wrote it");
        if (cut) {
            b.append("; the start of it is left out so that the file stays below GitHub's limit (the file keeps the end: its first line says how much)");
        }
        b.append(".\nTimes are the iPhone's clock, in UTC. One entry per line: time, process[pid], type, [subsystem:category], message.\n");
        b.append("It can hold the names of apps, Wi-Fi networks and accounts of this iPhone: look at it before you post it in public.\n\n");
        b.append("The reader (OneiOS's ioslog, read-only) said:\n").append(readerSaid.trim()).append('\n');
        return b.toString();
    }

    /** The zip's name from a time stamp (yyyyMMdd-HHmmss). */
    static String zipName(String stamp) {
        return "asoftware-ios27-log-" + stamp + ".zip";
    }

    /** What a reading made. */
    static final class Result {
        final File zip;
        final long textBytes, leftOut;
        final String readerSaid;

        Result(File zip, long textBytes, long leftOut, String readerSaid) {
            this.zip = zip;
            this.textBytes = textBytes;
            this.leftOut = leftOut;
            this.readerSaid = readerSaid;
        }

        /** One line for the screen. */
        String line() {
            return "iOS 27's last boot: " + HostedData.size(textBytes) + " of log text, " + HostedData.size(zip.length()) + " as a zip"
                    + (leftOut > 0 ? " (its start left out to fit GitHub's limit)" : "");
        }
    }

    /** The running reader, for Cancel. */
    interface Handle {
        void set(Process p);

        boolean cancelled();
    }

    /**
     * Reads the last boot of @store into @zip: runs the reader into a text file in @work, packs it (cut shorter until the zip is
     * below ZIP_MAX), deletes the text. Blocks: not on the UI thread. @handle gives Cancel the process to end.
     */
    static Result read(File reader, File store, File work, File zip, String app, Handle handle) throws IOException {
        if (!work.isDirectory() && !work.mkdirs() && !work.isDirectory()) {
            throw new IOException("cannot make " + work);
        }
        File text = new File(work, "last-boot.txt"), said = new File(work, "reader.txt");
        text.delete();
        try {
            Process p = new ProcessBuilder(command(reader, store, text)).redirectErrorStream(true).redirectOutput(said)
                    .directory(work).start();
            handle.set(p);
            try {
                if (!p.waitFor(WAIT_MIN, TimeUnit.MINUTES)) {
                    p.destroyForcibly();
                    throw new IOException("the reader did not finish in " + WAIT_MIN + " minutes");
                }
            } catch (InterruptedException e) {
                p.destroyForcibly();
                Thread.currentThread().interrupt();
                throw new IOException("interrupted");
            }
            String readerSaid = said.isFile() ? tail(said, 4000) : "";
            if (handle.cancelled()) {
                throw new IOException("cancelled");
            }
            if (p.exitValue() != 0 || !text.isFile()) {
                throw new IOException(failure(p.exitValue(), readerSaid));
            }
            long cap = TEXT_MAX, left;
            for (int i = 0; ; i++) {
                left = zip(text, zip, cap, about(app, readerSaid, text.length(), cutStart(text.length(), cap) > 0));
                long next = nextCap(cap, zip.length());
                if (next == cap || i >= 4) {
                    break;
                }
                cap = next;
            }
            return new Result(zip, text.length(), left, readerSaid);
        } finally {
            text.delete();
            said.delete();
        }
    }

    /** What the screen says when the reader failed: its last line (the reader names what it could not read), or its exit status. */
    static String failure(int status, String readerSaid) {
        String last = "";
        for (String l : readerSaid.split("\n")) {
            if (!l.trim().isEmpty()) {
                last = l.trim();
            }
        }
        if (last.length() > 400) {
            last = last.substring(0, 400) + "…";
        }
        return last.isEmpty() ? "the reader ended with status " + status : last;
    }

    /** The last @bytes of a small text file as text. */
    static String tail(File f, int bytes) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(f, "r")) {
            long start = Math.max(0, in.length() - bytes);
            in.seek(start);
            byte[] b = new byte[(int) (in.length() - start)];
            in.readFully(b);
            return new String(b, StandardCharsets.UTF_8);
        }
    }
}
