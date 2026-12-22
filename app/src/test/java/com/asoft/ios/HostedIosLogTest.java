package com.asoft.ios;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** HostedIosLog: when the log is read, the reader's command line, keeping the end of a long text, and the zip. */
public class HostedIosLogTest {
    private File dir;

    @Before
    public void dir() throws IOException {
        dir = Files.createTempDirectory("iosloglist").toFile();
    }

    @After
    public void clean() {
        File[] kids = dir.listFiles();
        if (kids != null) {
            for (File k : kids) {
                k.delete();
            }
        }
        dir.delete();
    }

    private File text(String s) throws IOException {
        File f = new File(dir, "t.txt");
        Files.write(f.toPath(), s.getBytes(StandardCharsets.UTF_8));
        return f;
    }

    private static String entry(File zip, String name) throws IOException {
        try (ZipFile z = new ZipFile(zip)) {
            ZipEntry e = z.getEntry(name);
            assertNotNull(name, e);
            try (InputStream in = z.getInputStream(e)) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[4096];
                int n;
                while ((n = in.read(b)) > 0) {
                    o.write(b, 0, n);
                }
                return new String(o.toByteArray(), StandardCharsets.UTF_8);
            }
        }
    }

    @Test
    public void refusalsAreInOrderAndAReadableStoreOfAStoppedIosPasses() {
        assertNull(HostedIosLog.refusal(true, true, false, true));
        assertTrue(HostedIosLog.refusal(false, true, false, true).contains("no reader"));
        assertTrue(HostedIosLog.refusal(true, false, false, true).contains("no iPhone data"));
        assertTrue(HostedIosLog.refusal(true, true, true, true).contains("Turn iOS 27 off"));
        assertTrue(HostedIosLog.refusal(true, true, false, false).contains("cannot be read"));
        // a running iOS is named before an unreadable file: the store is being written
        assertTrue(HostedIosLog.refusal(true, true, true, false).contains("Turn iOS 27 off"));
    }

    @Test
    public void commandReadsTheLastBootWithOurOwnReaderAndNoMount() {
        assertEquals(Arrays.asList("/lib/libioslog.so", "show", "/d/data.img", "--apfs", "own", "--boot", "last", "-o", "/w/out.txt"),
                HostedIosLog.command(new File("/lib/libioslog.so"), new File("/d/data.img"), new File("/w/out.txt")).stream()
                        .map(s -> s.replace('\\', '/').replaceFirst("^[A-Za-z]:", "")).collect(java.util.stream.Collectors.toList()));
    }

    @Test
    public void cutStartKeepsTheEnd() {
        assertEquals(0, HostedIosLog.cutStart(100, 100));
        assertEquals(0, HostedIosLog.cutStart(50, 100));
        assertEquals(30, HostedIosLog.cutStart(130, 100));
    }

    @Test
    public void nextCapShrinksOnlyWhenTheZipIsTooBig() {
        assertEquals(150_000_000L, HostedIosLog.nextCap(150_000_000L, 20_000_000L));
        long smaller = HostedIosLog.nextCap(150_000_000L, 48_000_000L);
        assertTrue(smaller < 150_000_000L / 2 + 1 && smaller >= HostedIosLog.TEXT_MIN);
        assertEquals(HostedIosLog.TEXT_MIN, HostedIosLog.nextCap(HostedIosLog.TEXT_MIN, 90_000_000L));
        assertEquals(HostedIosLog.TEXT_MIN, HostedIosLog.nextCap(10_000_000L, 900_000_000L));
    }

    @Test
    public void aTextThatFitsIsCopiedWhole() throws IOException {
        File t = text("a\nb\nc\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertEquals(0, HostedIosLog.copyTail(t, out, 100));
        assertEquals("a\nb\nc\n", out.toString("UTF-8"));
    }

    @Test
    public void aLongTextKeepsItsEndFromALineStart() throws IOException {
        // lines of 10 bytes; 3 bytes into line 3 is the cut: line 3 goes whole
        File t = text("line-0001\nline-0002\nline-0003\nline-0004\nline-0005\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        long left = HostedIosLog.copyTail(t, out, 23);
        String s = out.toString("UTF-8");
        assertEquals(30, left);
        assertTrue(s.startsWith("[the first 30 bytes of this boot's log (50 bytes) are left out"));
        assertTrue(s.endsWith("\nline-0004\nline-0005\n"));
        assertFalse(s.contains("line-0003"));
    }

    @Test
    public void aCutThatFallsOnALineStartLeavesNoLineHalf() throws IOException {
        File t = text("line-0001\nline-0002\nline-0003\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        // 20 bytes kept: the cut is exactly at the start of line 2 (byte 10); that line stays whole
        long left = HostedIosLog.copyTail(t, out, 20);
        assertEquals(10, left);
        assertTrue(out.toString("UTF-8").endsWith("]\nline-0002\nline-0003\n"));
    }

    @Test
    public void aCutLineWithMultiByteTextIsNotSplit() throws IOException {
        File t = text("ğğğğ\nüüüü\nsonuç\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        HostedIosLog.copyTail(t, out, 9);
        String s = out.toString("UTF-8");
        assertTrue(s.endsWith("sonuç\n"));
        assertFalse(s.contains("�"));
    }

    @Test
    public void zipHoldsTheNoteAndTheText() throws IOException {
        File t = text("one\ntwo\n");
        File z = new File(dir, "x.zip");
        assertEquals(0, HostedIosLog.zip(t, z, 1000, HostedIosLog.about("ASoftware iOS 1.2", "ioslog: 2 of 2 entries", 8, false)));
        assertEquals("one\ntwo\n", entry(z, HostedIosLog.TEXT_ENTRY));
        String about = entry(z, HostedIosLog.ABOUT_ENTRY);
        assertTrue(about.contains("ASoftware iOS 1.2"));
        assertTrue(about.contains("ioslog: 2 of 2 entries"));
        assertTrue(about.contains("look at it before you post it in public"));
        assertFalse(about.contains("left out"));
    }

    @Test
    public void aboutSaysWhenTheStartIsLeftOut() {
        assertTrue(HostedIosLog.about("a", "b", 5, true).contains("start of it is left out"));
    }

    @Test
    public void failureIsTheReadersLastLine() {
        assertEquals("ioslog: volume 2 (Data): the log folders hold no tracev3 file",
                HostedIosLog.failure(1, "x: volume read at checkpoint xid 15\nioslog: volume 2 (Data): the log folders hold no tracev3 file\n\n"));
        assertEquals("the reader ended with status 139", HostedIosLog.failure(139, "  \n"));
        assertTrue(HostedIosLog.failure(1, new String(new char[1000]).replace('\0', 'x')).length() <= 401);
    }

    @Test
    public void zipNameCarriesTheStamp() {
        assertEquals("asoftware-ios27-log-20261212-231500.zip", HostedIosLog.zipName("20261212-231500"));
    }

    @Test
    public void tailOfASmallFile() throws IOException {
        File t = text("0123456789");
        assertEquals("6789", HostedIosLog.tail(t, 4));
        assertEquals("0123456789", HostedIosLog.tail(t, 100));
    }
}
