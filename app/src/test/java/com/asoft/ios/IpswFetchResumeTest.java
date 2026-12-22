package com.asoft.ios;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class IpswFetchResumeTest {
    private static final int CHUNK = 1024;
    private static final byte[] DATA = new byte[3 * CHUNK + 17];
    static {
        new java.util.Random(16).nextBytes(DATA);
    }
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private File source() throws IOException {
        File zip = tmp.newFile("sample.ipsw");
        CRC32 crc = new CRC32();
        crc.update(DATA);
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip.toPath()))) {
            for (String name : new String[] {"first", "second"}) {
                ZipEntry entry = new ZipEntry(name);
                entry.setMethod(ZipEntry.STORED);
                entry.setSize(DATA.length);
                entry.setCrc(crc.getValue());
                out.putNextEntry(entry);
                out.write(DATA);
                out.closeEntry();
            }
        }
        return zip;
    }

    private static class Quiet implements IpswFetch.Listener {
        @Override public void progress(IpswFetch.Item item) {}
        @Override public void log(String line) {}
    }

    private IpswFetch prepare(File zip, List<IpswFetch.Item> items) throws IOException {
        IpswFetch f = new IpswFetch(zip.getPath(), new Quiet(), 1, CHUNK);
        f.prepare(f.index(), items);
        return f;
    }

    @Test
    public void interruptedTransferKeepsTheFinishedChunkOnResume() throws IOException {
        File zip = source();
        File out = new File(tmp.getRoot(), "first.bin");
        IpswFetch.Item item = new IpswFetch.Item("first", out, IpswFetch.Kind.FILE, DATA.length);
        List<IpswFetch.Item> items = Collections.singletonList(item);
        IpswFetch[] first = new IpswFetch[1];
        first[0] = new IpswFetch(zip.getPath(), new Quiet() {
            @Override public void progress(IpswFetch.Item progress) {
                if (progress.done.get() == CHUNK) {
                    first[0].stop();
                }
            }
        }, 1, CHUNK);
        first[0].prepare(first[0].index(), items);
        assertEquals("stopped", assertThrows(IOException.class, () -> first[0].run(items)).getMessage());
        assertEquals(Collections.singletonList("0"), Files.readAllLines(IpswFetch.doneFile(item).toPath()));
        IpswFetch resume = prepare(zip, items);
        assertEquals(DATA.length - CHUNK, IpswFetch.remaining(items, CHUNK));
        resume.run(items);
        assertEquals(DATA.length - CHUNK, resume.received.get());
        assertArrayEquals(DATA, Files.readAllBytes(out.toPath()));
    }

    @Test
    public void verifiedMarkerCannotStandInForAMissingFile() throws IOException {
        File zip = source();
        File out = new File(tmp.getRoot(), "first.bin");
        IpswFetch.Item item = new IpswFetch.Item("first", out, IpswFetch.Kind.FILE, DATA.length);
        List<IpswFetch.Item> items = Collections.singletonList(item);
        prepare(zip, items).run(items);
        assertTrue(IpswFetch.okFile(item).isFile());
        Files.delete(out.toPath());

        IpswFetch resume = prepare(zip, items);
        assertEquals(DATA.length, IpswFetch.remaining(items, CHUNK));
        resume.run(items);
        assertArrayEquals(DATA, Files.readAllBytes(out.toPath()));
    }

    @Test
    public void partialMarkerCannotStandInForAChunkOfATruncatedFile() throws IOException {
        File zip = source();
        File out = tmp.newFile("first.bin");
        IpswFetch.Item item = new IpswFetch.Item("first", out, IpswFetch.Kind.FILE, DATA.length);
        List<IpswFetch.Item> items = Collections.singletonList(item);
        Files.write(IpswFetch.doneFile(item).toPath(), "0\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        IpswFetch resume = prepare(zip, items);
        assertEquals(DATA.length, IpswFetch.remaining(items, CHUNK));
        resume.run(items);
        assertArrayEquals(DATA, Files.readAllBytes(out.toPath()));
    }

    @Test
    public void rebuildingSparseFileInvalidatesMarkersForEveryMember() throws IOException {
        File zip = source();
        File out = new File(tmp.getRoot(), "sparse.ipsw");
        IpswFetch.Item first = new IpswFetch.Item("first", out, IpswFetch.Kind.SPARSE, DATA.length);
        IpswFetch.Item second = new IpswFetch.Item("second", out, IpswFetch.Kind.SPARSE, DATA.length);
        List<IpswFetch.Item> items = java.util.Arrays.asList(first, second);
        prepare(zip, items).run(items);
        Files.delete(out.toPath());
        Files.delete(IpswFetch.okFile(first).toPath());
        Files.write(IpswFetch.doneFile(first).toPath(), "0\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        IpswFetch resume = prepare(zip, items);
        assertEquals(2L * DATA.length, IpswFetch.remaining(items, CHUNK));
        resume.run(items);
        try (RandomAccessFile reconstructed = new RandomAccessFile(out, "r")) {
            for (IpswFetch.Item item : items) {
                byte[] got = new byte[DATA.length];
                reconstructed.seek(item.entry.data);
                reconstructed.readFully(got);
                assertArrayEquals(DATA, got);
            }
        }
    }
}
