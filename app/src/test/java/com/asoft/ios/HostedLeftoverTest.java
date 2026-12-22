package com.asoft.ios;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.TreeMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** HostedLeftover: which processes are this install's xnuhost, the start decision, and the stop sequence on a fake clock. */
public class HostedLeftoverTest {
    private static final int UID = 10123, OTHER_UID = 10124, SELF = 4000;
    private static final String ENGINE = "/data/app/~~x/com.asoft.ios-y/lib/arm64/libxnuhost.so";
    private static final String OWN = nul(ENGINE, "--session-abi", "1", "--mode", "overlay", "--image", "/f/image");

    private static String nul(String... a) {
        return String.join("\u0000", a);
    }

    private static HostedLeftover.Entry e(int pid, int ppid, int uid, char state, String cmdline) {
        return new HostedLeftover.Entry(pid, ppid, uid, state, cmdline, "");
    }

    private static HostedLeftover.Entry xnu(int pid, int ppid) {
        return e(pid, ppid, UID, 'S', OWN);
    }

    private static List<Integer> pids(List<HostedLeftover.Entry> l) {
        List<Integer> out = new ArrayList<>();
        for (HostedLeftover.Entry x : l) {
            out.add(x.pid);
        }
        return out;
    }

    // -- which processes are ours

    @Test
    public void aMainProcessAloneIsTheList() {
        List<HostedLeftover.Entry> all = Arrays.asList(e(1, 0, 0, 'S', "init"), xnu(500, 1), e(900, 1, UID, 'S', "com.asoft.ios"));
        assertEquals(Collections.singletonList(500), pids(HostedLeftover.ours(all, UID, SELF)));
    }

    @Test
    public void theMainProcessItsFactoryAndTasksAreAllOurs() {
        List<HostedLeftover.Entry> all = Arrays.asList(xnu(500, 1), xnu(501, 500), xnu(502, 500), xnu(510, 501), e(900, 1, UID, 'S', "x"));
        assertEquals(Arrays.asList(500, 501, 502, 510), pids(HostedLeftover.ours(all, UID, SELF)));
    }

    @Test
    public void aProcessOfAnotherUidIsNotOursWhateverItsCommandLine() {
        List<HostedLeftover.Entry> all = Arrays.asList(e(500, 1, OTHER_UID, 'S', OWN), e(501, 1, 0, 'S', OWN), e(502, 1, -1, 'S', OWN));
        assertTrue(HostedLeftover.ours(all, UID, SELF).isEmpty());
    }

    @Test
    public void anotherAppsProcessWithASimilarNameIsNotOurs() {
        String similar = nul("/data/app/~~z/com.other-w/lib/arm64/libxnuhost.so", "--session-abi", "1", "--mode", "overlay");
        List<HostedLeftover.Entry> all = Arrays.asList(
                e(500, 1, OTHER_UID, 'S', similar),                                   // another app: its own uid
                e(501, 1, UID, 'S', nul("/x/libxnuhost2.so", "--session-abi", "1", "--mode", "overlay")),
                e(502, 1, UID, 'S', nul("/x/xnuhost", "--session-abi", "1", "--mode", "overlay")),
                e(503, 1, UID, 'S', nul("libxnuhost.so.bak", "--session-abi", "1", "--mode", "overlay")));
        assertTrue(pids(HostedLeftover.ours(all, UID, SELF)).toString(), HostedLeftover.ours(all, UID, SELF).isEmpty());
    }

    @Test
    public void theEnginesSelfTestAndOtherModesAreNotARun() {
        List<HostedLeftover.Entry> all = Arrays.asList(
                e(500, 1, UID, 'S', nul(ENGINE, "--selftest")),
                e(501, 1, UID, 'S', nul(ENGINE, "--session-abi", "1", "--mode", "takeover", "--image", "x")),
                e(502, 1, UID, 'S', ""));
        assertTrue(HostedLeftover.ours(all, UID, SELF).isEmpty());
    }

    @Test
    public void aZombieAndThisProcessAreLeftOut() {
        List<HostedLeftover.Entry> all = Arrays.asList(e(500, 1, UID, 'Z', OWN), e(501, 1, UID, 'X', OWN), e(SELF, 1, UID, 'S', OWN), xnu(502, 1));
        assertEquals(Collections.singletonList(502), pids(HostedLeftover.ours(all, UID, SELF)));
    }

    @Test
    public void aTaskThatChangedItsOwnTitleIsOursByItsProgramFile() {
        HostedLeftover.Entry retitled = new HostedLeftover.Entry(600, 500, UID, 'S', "xnuhost-task 3", ENGINE);
        HostedLeftover.Entry deleted = new HostedLeftover.Entry(601, 500, UID, 'S', "", ENGINE + " (deleted)");
        HostedLeftover.Entry selftest = new HostedLeftover.Entry(602, 1, UID, 'S', nul("libxnuhost.so", "--selftest"), ENGINE);
        HostedLeftover.Entry other = new HostedLeftover.Entry(603, 1, UID, 'S', "sh", "/system/bin/sh");
        assertEquals(Arrays.asList(600, 601), pids(HostedLeftover.ours(Arrays.asList(retitled, deleted, selftest, other), UID, SELF)));
    }

    // -- /proc as files

    private File proc;

    @Before
    public void proc() throws IOException {
        proc = Files.createTempDirectory("fakeproc").toFile();
    }

    @After
    public void clean() {
        delete(proc);
    }

    private static void delete(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                delete(k);
            }
        }
        f.delete();
    }

    private void fake(int pid, int ppid, int uid, char state, String comm, String cmdline) throws IOException {
        File d = new File(proc, String.valueOf(pid));
        assertTrue(d.mkdirs());
        Files.write(new File(d, "stat").toPath(), (pid + " (" + comm + ") " + state + " " + ppid + " 1 1 0 -1 4194560").getBytes(StandardCharsets.ISO_8859_1));
        Files.write(new File(d, "status").toPath(), ("Name:\t" + comm + "\nState:\t" + state + "\nUid:\t" + uid + "\t" + uid + "\t" + uid + "\t" + uid + "\n")
                .getBytes(StandardCharsets.ISO_8859_1));
        Files.write(new File(d, "cmdline").toPath(), cmdline.getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    public void aFakeProcTreeIsReadAndFiltered() throws IOException {
        fake(1, 0, 0, 'S', "init", "/init");
        fake(500, 1, UID, 'S', "libxnuhost.so", OWN);
        fake(501, 500, UID, 'S', "libxnuhost (task)", OWN);          // a comm with a space and a bracket
        fake(502, 500, UID, 'D', "libxnuhost.so", OWN);
        fake(700, 1, OTHER_UID, 'S', "libxnuhost.so", OWN);
        fake(800, 1, UID, 'S', "main", "com.asoft.ios");
        Files.write(new File(proc, "cpuinfo").toPath(), new byte[0]);          // not a process
        File broken = new File(proc, "900");
        assertTrue(broken.mkdirs());                                           // a process that went while it was read: no files
        List<HostedLeftover.Entry> all = HostedLeftover.read(proc);
        assertEquals(6, all.size());
        assertEquals(Arrays.asList(500, 501, 502), pids(sorted(HostedLeftover.ours(all, UID, SELF))));
        HostedLeftover.Entry task = null;
        for (HostedLeftover.Entry x : all) {
            if (x.pid == 501) {
                task = x;
            }
        }
        assertEquals(500, task.ppid);
        assertEquals(UID, task.uid);
        assertEquals('S', task.state);
    }

    private static List<HostedLeftover.Entry> sorted(List<HostedLeftover.Entry> l) {
        List<HostedLeftover.Entry> c = new ArrayList<>(l);
        Collections.sort(c, (a, b) -> Integer.compare(a.pid, b.pid));
        return c;
    }

    @Test
    public void aDeadMainWithLiveTasksIsStillAList() throws IOException {
        fake(501, 1, UID, 'S', "libxnuhost.so", OWN);                         // tasks reparented to init
        fake(502, 1, UID, 'S', "libxnuhost.so", OWN);
        List<HostedLeftover.Entry> ours = HostedLeftover.ours(HostedLeftover.read(proc), UID, SELF);
        assertEquals(2, ours.size());
        assertEquals(0, HostedLeftover.main(ours, 500));                      // the pid file's pid is not there, two roots: no main
    }

    @Test
    public void theUidIsTheFirstNumberOfTheUidLine() {
        assertEquals(10123, HostedLeftover.uidOf("Name:\tx\nUid:\t10123\t10124\t10125\t10126\nGid:\t1\n"));
        assertEquals(-1, HostedLeftover.uidOf("Name:\tx\n"));
        assertEquals(-1, HostedLeftover.uidOf("Uid:\tabc\n"));
    }

    // -- the main process

    @Test
    public void theMainIsTheOneInThePidFileElseTheTreesOnlyRoot() {
        List<HostedLeftover.Entry> tree = Arrays.asList(xnu(500, 1), xnu(501, 500), xnu(502, 501));
        assertEquals(500, HostedLeftover.main(tree, 500));
        assertEquals(501, HostedLeftover.main(tree, 501));        // the pid file says so
        assertEquals(500, HostedLeftover.main(tree, 0));          // no pid file: the one root
        assertEquals(500, HostedLeftover.main(tree, 999));        // a pid file of a process that is not in the tree
        assertEquals(0, HostedLeftover.main(Arrays.asList(xnu(501, 1), xnu(502, 1)), 0));
        assertEquals(0, HostedLeftover.main(Collections.<HostedLeftover.Entry>emptyList(), 0));
    }

    // -- the start decision

    @Test
    public void aStartFollowsARunMeetsALeftoverOrIsClean() {
        List<HostedLeftover.Entry> some = Arrays.asList(xnu(500, 1));
        List<HostedLeftover.Entry> none = Collections.emptyList();
        assertEquals(HostedLeftover.Start.FOLLOWED, HostedLeftover.decide(true, some));
        assertEquals(HostedLeftover.Start.FOLLOWED, HostedLeftover.decide(true, none));
        assertEquals(HostedLeftover.Start.LEFTOVER, HostedLeftover.decide(false, some));
        assertEquals(HostedLeftover.Start.CLEAN, HostedLeftover.decide(false, none));
    }

    // -- the stop sequence, on a fake clock

    /** A tree of processes: each ends @termMs after TERM (-1: never) and @killMs after KILL (-1: never). The clock moves with sleep(). */
    private static final class Fake implements HostedLeftover.Host {
        long t;
        final Map<Integer, HostedLeftover.Entry> procs = new TreeMap<>();
        final Map<Integer, long[]> ends = new TreeMap<>();     // pid -> {termMs, killMs}
        final Map<Integer, Long> termedAt = new TreeMap<>(), killedAt = new TreeMap<>();
        final List<String> signals = new ArrayList<>();
        /** processes that end when their parent has (xnuhost's own shutdown ends its tasks) */
        final Set<Integer> tied = new HashSet<>();
        int pidFile;

        Fake add(HostedLeftover.Entry x, long termMs, long killMs) {
            procs.put(x.pid, x);
            ends.put(x.pid, new long[] {termMs, killMs});
            return this;
        }

        Fake addTied(HostedLeftover.Entry x) {
            tied.add(x.pid);
            return add(x, -1, -1);
        }

        private void settle() {
            boolean changed = true;
            while (changed) {
                changed = false;
                for (int pid : new ArrayList<>(procs.keySet())) {
                    long[] en = ends.get(pid);
                    Long tt = termedAt.get(pid), kt = killedAt.get(pid);
                    if ((tt != null && en[0] >= 0 && t >= tt + en[0]) || (kt != null && en[1] >= 0 && t >= kt + en[1])
                            || (tied.contains(pid) && !procs.containsKey(procs.get(pid).ppid))) {
                        procs.remove(pid);
                        changed = true;
                    }
                }
            }
        }

        @Override
        public List<HostedLeftover.Entry> list() {
            settle();
            return new ArrayList<>(procs.values());
        }

        @Override
        public int pidFile() {
            return pidFile;
        }

        @Override
        public void term(int pid) {
            signals.add("TERM " + pid);
            if (procs.containsKey(pid) && !termedAt.containsKey(pid)) {
                termedAt.put(pid, t);
            }
        }

        @Override
        public void kill(int pid) {
            signals.add("KILL " + pid);
            if (procs.containsKey(pid) && !killedAt.containsKey(pid)) {
                killedAt.put(pid, t);
            }
        }

        @Override
        public long now() {
            return t;
        }

        @Override
        public void sleep(long ms) {
            t += ms;
        }
    }

    @Test
    public void nothingThereMeansNothingIsDoneAndNothingSignalled() {
        Fake f = new Fake();
        HostedLeftover.Result r = HostedLeftover.stopAll(f, 20_000, 15_000);
        assertEquals(HostedLeftover.Outcome.NONE, r.outcome);
        assertTrue(f.signals.isEmpty());
        assertEquals(0, f.t);
    }

    @Test
    public void aTreeThatEndsOnTermIsToldOnlyThroughItsMain() {
        Fake f = new Fake().add(xnu(500, 1), 1_500, -1).addTied(xnu(501, 500)).addTied(xnu(502, 500));
        f.pidFile = 500;
        HostedLeftover.Result r = HostedLeftover.stopAll(f, 20_000, 15_000);
        assertEquals(HostedLeftover.Outcome.TERM, r.outcome);
        assertTrue(r.gone());
        // the tasks go with the main (xnuhost's own shutdown): one TERM, to the main, and no KILL
        assertEquals(Collections.singletonList("TERM 500"), f.signals);
        assertTrue(f.t >= 1_500 && f.t < 3_000);
    }

    @Test
    public void aTreeThatIgnoresTermGetsKillForEveryProcessLeftAndThenEnds() {
        Fake f = new Fake().add(xnu(500, 1), 1_000, -1).add(xnu(501, 500), -1, 300).add(xnu(502, 500), -1, 2_000);
        f.pidFile = 500;
        HostedLeftover.Result r = HostedLeftover.stopAll(f, 20_000, 15_000);
        assertEquals(HostedLeftover.Outcome.KILL, r.outcome);
        assertTrue(r.gone());
        // the main went on TERM; the tasks, told by a TERM once the main was gone, ignored it and got KILL after the 20 s
        assertEquals(Arrays.asList("TERM 500", "TERM 501", "TERM 502", "KILL 501", "KILL 502"), f.signals);
        assertTrue("KILL comes after the TERM wait: " + f.t, f.t >= 20_000 && f.t < 22_500);
    }

    @Test
    public void aTreeThatNeverEndsIsStuckAfterTheTwoWaitsAndNeverSignalledMoreThanOnceEach() {
        Fake f = new Fake().add(xnu(500, 1), -1, -1).add(xnu(501, 500), -1, -1);
        f.pidFile = 500;
        HostedLeftover.Result r = HostedLeftover.stopAll(f, 20_000, 15_000);
        assertEquals(HostedLeftover.Outcome.STUCK, r.outcome);
        assertFalse(r.gone());
        assertEquals(2, r.left.size());
        assertEquals(Arrays.asList("TERM 500", "KILL 500", "KILL 501"), f.signals);
        assertTrue("the waits are 20 s and 15 s: " + f.t, f.t >= 35_000 && f.t < 36_000);
        assertTrue(r.text, r.text.contains("500") && r.text.contains("501"));
    }

    @Test
    public void aDeadMainWithLiveTasksGetsTermForAllOfThem() {
        Fake f = new Fake().add(xnu(501, 1), 800, -1).add(xnu(502, 1), 1_200, -1);
        f.pidFile = 500;                    // the pid file's process is gone
        HostedLeftover.Result r = HostedLeftover.stopAll(f, 20_000, 15_000);
        assertEquals(HostedLeftover.Outcome.TERM, r.outcome);
        assertEquals(Arrays.asList("TERM 501", "TERM 502"), f.signals);
    }

    @Test
    public void whenOnlyTheMainEndsAndTasksStayTheyAreToldToo() {
        Fake f = new Fake().add(xnu(500, 1), 600, -1).add(xnu(501, 500), 3_000, -1);     // the task needs its own TERM
        f.pidFile = 500;
        HostedLeftover.Result r = HostedLeftover.stopAll(f, 20_000, 15_000);
        assertEquals(HostedLeftover.Outcome.TERM, r.outcome);
        assertEquals(Arrays.asList("TERM 500", "TERM 501"), f.signals);
    }

    @Test
    public void anInterruptedWaitReportsWhatIsLeft() {
        // a Host whose sleep is interrupted: the result is STUCK while something is there
        HostedLeftover.Host h = new HostedLeftover.Host() {
            @Override public List<HostedLeftover.Entry> list() { return Arrays.asList(xnu(500, 1)); }
            @Override public int pidFile() { return 500; }
            @Override public void term(int pid) { }
            @Override public void kill(int pid) { }
            @Override public long now() { return 0; }
            @Override public void sleep(long ms) throws InterruptedException { throw new InterruptedException(); }
        };
        HostedLeftover.Result r = HostedLeftover.stopAll(h, 20_000, 15_000);
        assertEquals(HostedLeftover.Outcome.STUCK, r.outcome);
        assertTrue(Thread.interrupted());       // the flag is set again (and cleared here)
    }

    @Test
    public void theTextsTheyReadSayWhatToDoAndAreNotCrashes() {
        assertTrue(HostedLeftover.CLEARING.startsWith("iOS 27 was still running from before."));
        assertTrue(HostedLeftover.STUCK.contains("Restarting the phone"));
        assertFalse(HostedLeftover.STUCK.toLowerCase().contains("crash"));
        assertFalse(HostedLeftover.IN_USE.toLowerCase().contains("crash"));
    }
}
