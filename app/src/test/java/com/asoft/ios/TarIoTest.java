package com.asoft.ios;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.Collections;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class TarIoTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private File archive() throws IOException {
        File tar = tmp.newFile("job.tar");
        TarIo.write(tar, Collections.singletonMap("result.txt", "done"));
        return tar;
    }

    @Test
    public void readsValidHelperOutput() throws IOException {
        File tar = archive();
        File out = tmp.newFolder();
        assertEquals(Collections.singletonList("result.txt"), TarIo.read(tar, tar.length(), out));
        assertEquals("done", new String(Files.readAllBytes(new File(out, "result.txt").toPath()), java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    public void corruptedHeaderProducesAnIoErrorBeforeCreatingTheOutputFile() throws IOException {
        File tar = archive();
        File out = tmp.newFolder();
        try (RandomAccessFile file = new RandomAccessFile(tar, "rw")) {
            file.seek(124);
            file.writeByte('p');
        }
        IOException bad = assertThrows(IOException.class, () -> TarIo.read(tar, tar.length(), out));
        assertTrue(bad.getMessage(), bad.getMessage().contains("tar header at byte 0"));
        assertFalse(new File(out, "result.txt").exists());
    }

    @Test
    public void rejectsAnEntryThatDoesNotFitInTheReportedOutputLength() throws IOException {
        File tar = archive();
        File out = tmp.newFolder();
        IOException bad = assertThrows(IOException.class, () -> TarIo.read(tar, 514, out));
        assertTrue(bad.getMessage(), bad.getMessage().contains("tar ends early"));
        assertFalse(new File(out, "result.txt").exists());
    }
}
