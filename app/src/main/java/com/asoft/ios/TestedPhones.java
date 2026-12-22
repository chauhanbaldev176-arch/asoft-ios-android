package com.asoft.ios;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The project's list of tested phones (devices.json at the root of the app's repository), and the question
 * "is this phone on it". Pure: no Android in here (TestedPhonesTest).
 *
 * A row has a SoC (empty = any), a GPU name or, in a row without a SoC, a GPU family ("Mali": every Mali), the
 * guests it is about (empty = all of them: "ios26", "ios16", "watch", "ios27") and a state, "works" or "fails". The device
 * key of a phone is its SoC, plus its GPU for iOS 26 and the watch; iOS 16 does not use the GPU, so its key is the SoC.
 * iOS 27 (the hosted XNU mode) uses the GPU, but only an Adreno one (HostedGate), which a Qualcomm SoC names by itself, so
 * its key is the SoC too: it does not wait for the iOS 26 GPU check's name of the GPU.
 * A GPU name may carry the "Turnip " the app's own driver puts in front of it, in a row or in the phone's name.
 *
 * Format of devices.json (also tools/devices-md.py's header). A row: "soc", "gpu", "os" (guest keys), "state", "phone", "note",
 * and optionally "phones": the phone models that have reported for the row (see below). "version" stays 1: a reader
 * ignores what it does not know. The guest keys are "ios26", "ios16", "watch", "ios27" and "ios27-open" ({@link #IOS27_OPEN}):
 * iOS 27 where more reports are wanted even on a chip that is listed, because phones of one chip differ (speed, heat, a
 * foldable's touch). The app of 0.1.9 and earlier knows no "ios27-open": a row whose "os" has only that key is a row of no
 * guest to it (matches() asks os.contains(guest)), so it neither counts as "works" for iOS 27 nor for the report's offer there,
 * and its "phones" field is an unknown field it skips. From the next version on "ios27-open" counts as iOS 27 for every verdict
 * and quote, but the works-report offer for iOS 27 stops only for a phone MODEL in the row's "phones" ({@link #modelListed}),
 * not for the whole chip. A row with the plain "ios27" key keeps the per-chip rule.
 */
final class TestedPhones {
    private TestedPhones() {}

    static final String URL = "https://raw.githubusercontent.com/alpersamur3/asoft-ios-android/main/devices.json";

    static final String IOS26 = "ios26", IOS16 = "ios16", WATCH = "watch", IOS27 = "ios27";
    /** iOS 27 where the list still collects reports per phone model (see the class comment). Not a guest of its own. */
    static final String IOS27_OPEN = "ios27-open";

    /** Whether @guest's device key has the GPU's name in it (iOS 26 and the watch); iOS 16's and iOS 27's is the SoC alone. */
    static boolean gpuKey(String guest) {
        return IOS26.equals(guest) || WATCH.equals(guest);
    }

    enum Verdict { NONE, WORKS, FAILS }

    static final class Entry {
        final String soc, gpu, phone, note;
        final boolean works;
        final List<String> os;
        /** the phone models that reported for this row, as {@link #modelKey} (empty when the row has none) */
        final List<String> phones;

        Entry(String soc, String gpu, List<String> os, boolean works, String phone, String note) {
            this(soc, gpu, os, works, phone, note, new ArrayList<String>());
        }

        Entry(String soc, String gpu, List<String> os, boolean works, String phone, String note, List<String> phones) {
            this.phones = phones;
            this.soc = soc;
            this.gpu = gpu;
            this.os = os;
            this.works = works;
            this.phone = phone;
            this.note = note;
        }
    }

    /** Case, "(TM)" and spaces do not count: "Adreno (TM) 830" is "adreno 830" is "Adreno830". */
    static String norm(String s) {
        if (s == null) {
            return "";
        }
        return s.toLowerCase(Locale.ROOT).replace("(tm)", "").replace("(r)", "").replaceAll("\\s+", "");
    }

    /** A GPU name as a key: norm, without the "Turnip " in front ("Turnip Adreno (TM) 735" is "Adreno (TM) 735"). */
    static String gpuName(String s) {
        String k = norm(s);
        return k.startsWith("turnip") && k.length() > "turnip".length() ? k.substring("turnip".length()) : k;
    }

    /**
     * The rows of @json; null when it is no list at all (not JSON, no "devices" array). Unknown fields are
     * ignored, and a row that is not an object, has no SoC and no GPU, or a state other than works/fails is skipped.
     */
    static List<Entry> parse(String json) {
        Object root = MiniJson.parse(json);
        if (!(root instanceof Map)) {
            return null;
        }
        Object d = ((Map<?, ?>) root).get("devices");
        if (!(d instanceof List)) {
            return null;
        }
        List<Entry> out = new ArrayList<>();
        for (Object o : (List<?>) d) {
            if (!(o instanceof Map)) {
                continue;
            }
            Map<?, ?> m = (Map<?, ?>) o;
            String state = MiniJson.str(m, "state").trim().toLowerCase(Locale.ROOT);
            String soc = MiniJson.str(m, "soc").trim(), gpu = MiniJson.str(m, "gpu").trim();
            if (!state.equals("works") && !state.equals("fails") || soc.isEmpty() && gpu.isEmpty()) {
                continue;
            }
            List<String> os = new ArrayList<>();
            if (m.get("os") instanceof List) {
                for (Object g : (List<?>) m.get("os")) {
                    if (g instanceof String) {
                        os.add(((String) g).trim().toLowerCase(Locale.ROOT));
                    }
                }
            }
            List<String> phones = new ArrayList<>();
            if (m.get("phones") instanceof List) {
                for (Object g : (List<?>) m.get("phones")) {
                    if (g instanceof String && !modelKey((String) g).isEmpty()) {
                        phones.add(modelKey((String) g));
                    }
                }
            }
            out.add(new Entry(soc, gpu, os, state.equals("works"), MiniJson.str(m, "phone"), MiniJson.str(m, "note"), phones));
        }
        return out;
    }

    /** Whether the row's guest list names @guest; "ios27-open" is iOS 27 too (an older app does not know it). */
    private static boolean forGuest(Entry e, String guest) {
        return e.os.contains(guest) || IOS27.equals(guest) && e.os.contains(IOS27_OPEN);
    }

    /** A phone model as it is compared: trimmed, white space collapsed, case ignored ("razr plus 2023" is "RAZR  Plus 2023"). */
    static String modelKey(String model) {
        return model == null ? "" : model.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static boolean matches(Entry e, String soc, String gpu, String guest) {
        if (!e.os.isEmpty() && !forGuest(e, guest)) {
            return false;
        }
        boolean needGpu = gpuKey(guest);
        if (!e.soc.isEmpty()) {
            // a row with a SoC is about that SoC: its GPU only has to be the same name where the guest uses one
            return !norm(soc).isEmpty() && norm(e.soc).equals(norm(soc))
                    && (!needGpu || e.gpu.isEmpty() || gpuName(e.gpu).equals(gpuName(gpu)));
        }
        // a row without a SoC is a GPU family ("Mali", "PowerVR"): any GPU whose name has it in; iOS 16 and iOS 27 have no GPU key
        return needGpu && !norm(gpu).isEmpty() && norm(gpu).contains(norm(e.gpu));
    }

    /** What the list says of this phone for @guest; works wins over fails when rows of both kinds match. */
    static Verdict lookup(List<Entry> list, String soc, String gpu, String guest) {
        Verdict v = Verdict.NONE;
        if (list == null) {
            return v;
        }
        for (Entry e : list) {
            if (matches(e, soc, gpu, guest)) {
                if (e.works) {
                    return Verdict.WORKS;
                }
                v = Verdict.FAILS;
            }
        }
        return v;
    }

    /**
     * Whether the list says so little about this phone for @guest that the works report is still wanted: false when a "works"
     * row matches the chip, except for iOS 27 where the row is an "ios27-open" one (and not also a plain "ios27" one): that
     * row silences the offer only when @model is one of its "phones". @model is Build.MODEL ({@link WorksText#modelOf}).
     */
    static boolean listedFor(List<Entry> list, String soc, String gpu, String guest, String model) {
        if (list == null) {
            return false;
        }
        String key = modelKey(model);
        for (Entry e : list) {
            if (!e.works || !matches(e, soc, gpu, guest)) {
                continue;
            }
            boolean open = IOS27.equals(guest) && e.os.contains(IOS27_OPEN) && !e.os.contains(IOS27);
            if (!open || !key.isEmpty() && e.phones.contains(key)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The row behind {@link #lookup}: the first "works" row that matches, else the first "fails" one, null when none does.
     * The first-run screen quotes its note (OnboardingPick).
     */
    static Entry find(List<Entry> list, String soc, String gpu, String guest) {
        Entry fails = null;
        if (list == null) {
            return null;
        }
        for (Entry e : list) {
            if (matches(e, soc, gpu, guest)) {
                if (e.works) {
                    return e;
                }
                if (fails == null) {
                    fails = e;
                }
            }
        }
        return fails;
    }
}
