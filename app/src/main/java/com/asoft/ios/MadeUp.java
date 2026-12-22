package com.asoft.ios;

/**
 * Where the made-up port of this run of the app is kept (MadePort): the one the person accepted on this phone, and what a
 * check of the hard floors said when the phone was refused. {@link RootedDevice#portOf} answers with the accepted one when the
 * phone has no real port, so everything that reads "the phone's port" (the Start question, the stage's port.conf, the flags,
 * the report) sees it the same way. What was accepted is kept by the app (RootedPrefs.madeUp, text from {@link #encode}) and
 * made again with {@link #restore} when the app starts: it is rebuilt from the phone's facts, never read as a file. Pure but
 * for the two static holders. Covered by MadeUpTest.
 */
final class MadeUp {
    private MadeUp() {
    }

    private static PortFile accepted;
    private static RootedDevice.Phone acceptedFor;
    private static String refusal;
    private static RootedDevice.Phone refusedFor;

    private static final char SEP = '\u001f';

    private static boolean same(RootedDevice.Phone a, RootedDevice.Phone b) {
        return a != null && b != null && a.model.equals(b.model) && a.device.equals(b.device) && a.soc.equals(b.soc);
    }

    /** The made-up port accepted for @phone; null when there is none. */
    static synchronized PortFile acceptedFor(RootedDevice.Phone phone) {
        return same(acceptedFor, phone) ? accepted : null;
    }

    static synchronized void accept(RootedDevice.Phone phone, PortFile port) {
        accepted = port;
        acceptedFor = phone;
        refusal = null;
        refusedFor = null;
    }

    /** Takes the accepted port away (a test; and a phone that fails the check again). */
    static synchronized void forget() {
        accepted = null;
        acceptedFor = null;
        refusal = null;
        refusedFor = null;
    }

    /** Remembers that @phone fails a hard floor; @names is MadePort.floorNames of the floors. */
    static synchronized void refuse(RootedDevice.Phone phone, String names) {
        accepted = null;
        acceptedFor = null;
        refusal = names == null || names.isEmpty() ? null : names;
        refusedFor = refusal == null ? null : phone;
    }

    /** The names of the floors @phone failed in a check of this run; null when none was found. */
    static synchronized String refusedFloors(RootedDevice.Phone phone) {
        return refusal != null && same(refusedFor, phone) ? refusal : null;
    }

    // ---- kept by the app ----

    /** What the app keeps of an accepted port: the app's version, the phone, its SoC maker, its panel and its clock caps. */
    static String encode(int versionCode, RootedDevice.Phone phone, String socManufacturer, MadePort.Panel panel, MadePort.Clocks clocks) {
        return String.join(String.valueOf(SEP), "2", String.valueOf(versionCode), phone.model, phone.device, phone.soc,
                socManufacturer == null ? "" : socManufacturer, String.valueOf(panel.width), String.valueOf(panel.height),
                String.valueOf(panel.hz), clocks.word());
    }

    /**
     * Makes the accepted port again from @saved when it was kept by this version of the app for @here and builds without a
     * problem; true when it did (and is now accepted). Anything else (nothing kept, an older app's text, another phone) is false.
     */
    static boolean restore(String saved, int versionCode, RootedDevice.Phone here) {
        if (saved == null || saved.isEmpty() || here == null) {
            return false;
        }
        String[] p = saved.split(String.valueOf(SEP), -1);
        try {
            if (p.length != 10 || !p[0].equals("2") || Integer.parseInt(p[1]) != versionCode) {
                return false;
            }
            RootedDevice.Phone kept = new RootedDevice.Phone(p[2], p[3], p[4]);
            if (!same(kept, here)) {
                return false;
            }
            MadePort.Clocks clocks = MadePort.Clocks.ofWord(p[9]);
            if (clocks == null) {
                return false;
            }
            MadePort.Result r = MadePort.build(kept, p[5], new MadePort.Panel(Integer.parseInt(p[6]), Integer.parseInt(p[7]),
                    Integer.parseInt(p[8])), clocks);
            if (r.port == null) {
                return false;
            }
            accept(here, r.port);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
