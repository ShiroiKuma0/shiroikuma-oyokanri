// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.processreaper;

import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.Context;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.muntashirakon.AppManager.runner.Runner;

/**
 * Fork (白い熊, 2026-12-13): what makes the monitor answer "why is the phone slow?" at a glance.
 *
 * <p>On 2026-12-13 the phone crawled with a live wallpaper, 自由作業盤 (11 overlays) and the compositor
 * each burning half a core all the time, and the CPU capped by heat. The monitor showed all three,
 * but ranked by the last 2-second refresh only, so the order changed with every refresh, and the
 * monitor's own queries ({@code dumpsys}) pushed 応用管理 and {@code system_server} to the top. Nothing
 * said "two of eight cores are busy all the time" and nothing showed the speed cap.
 *
 * <p>This class keeps the per-process tick samples of the last {@link #WINDOW_MS} so every row can be
 * ranked by its 30-second average, and reads the whole-phone figures that ride on the same shell
 * command as the per-process {@code /proc/<pid>/stat} batch: {@code /proc/stat} (busy cores), the
 * cpufreq policies (speed cap) and the two {@code /proc/vmstat} counters (which the app itself cannot
 * read on this phone — the header showed "Refaults —/s" for ever). Load thread only, apart from the
 * wallpaper and overlay readers, which are called from it too.
 */
public final class CpuLoad {
    static final long CLK_TCK = 100L;
    /** The averaging window of the default CPU ranking. */
    static final long WINDOW_MS = 30_000L;

    /** Appended to the per-process stat batch; everything after it is parsed here. */
    static final String SYSTEM_SECTION = "@@SYS@@";
    static final String SHELL_TAIL = "; echo " + SYSTEM_SECTION + "; cat /proc/stat 2>/dev/null; echo @@FREQ@@;"
            + " for p in /sys/devices/system/cpu/cpufreq/policy*; do echo \"${p##*/} $(cat $p/scaling_max_freq)"
            + " $(cat $p/cpuinfo_max_freq) $(cat $p/scaling_cur_freq) $(cat $p/related_cpus)\"; done 2>/dev/null;"
            + " echo @@VM@@; grep -e '^workingset_refault' -e '^pgmajfault ' /proc/vmstat 2>/dev/null; true";

    /** One frequency domain (cluster). Frequencies in kHz, as the kernel gives them. */
    static final class Policy {
        @NonNull
        final String name;
        /**
         * Fork (+154): the cap that held for most of the window — the median of every
         * {@code scaling_max_freq} reading in it. Huawei's governor rewrites the cap several times a
         * second (2.18 GHz on a touch boost, a few hundred MHz when idle, 2.05 GHz most of the time),
         * so one reading says nothing; +153 learned a boost as the limit.
         */
        long maxKHz;
        /** The cap as read in this sample. */
        final long instantKHz;
        /** Readings behind {@link #maxKHz}. */
        int capSamples = 1;
        final long hwMaxKHz;
        final long curKHz;
        @NonNull
        final String cpus;
        /**
         * Fork (白い熊, 2026-12-13): the standing limit — the highest {@code scaling_max_freq} seen while the
         * thermal status was 0. On this phone Huawei holds the small and middle cores below their
         * hardware maximum at all times (1.40 of 1.55, 2.05 of 2.18 GHz), performance mode or not, so
         * only a cap below this is heat throttling. -1 until known.
         */
        long standingKHz = -1;

        Policy(@NonNull String name, long maxKHz, long hwMaxKHz, long curKHz, @NonNull String cpus) {
            this.name = name;
            this.maxKHz = maxKHz;
            this.instantKHz = maxKHz;
            this.hwMaxKHz = hwMaxKHz;
            this.curKHz = curKHz;
            this.cpus = cpus;
        }

        double ratio() {
            return hwMaxKHz > 0 && maxKHz > 0 ? (double) maxKHz / hwMaxKHz : 1;
        }

        /** A standing limit has been learned (at thermal status 0). */
        boolean standingConfirmed;

        /** The cap against the standing limit; 1 when unknown. */
        double throttleRatio() {
            return standingKHz > 0 && maxKHz > 0 ? (double) maxKHz / standingKHz : 1;
        }
    }

    /** One sensor of the thermal HAL, as {@code dumpsys thermalservice} gives it. */
    static final class Sensor {
        @NonNull
        final String name;
        final int type;      // 0 CPU, 1 GPU, 2 battery, 3 skin, …
        final double celsius;
        final int status;    // the sensor's own throttling level, 0 = none
        @Nullable
        String thresholds;   // "55 / 65 / 75 / 80 / 85 / 95"
        /** The temperature at which this sensor starts to throttle; NaN when unknown. */
        double firstThreshold = Double.NaN;

        /** How close to throttling: temperature over the first threshold (1 = at it). */
        double heatRatio() {
            return Double.isNaN(firstThreshold) || firstThreshold <= 0 ? Double.NaN : celsius / firstThreshold;
        }

        Sensor(@NonNull String name, int type, double celsius, int status) {
            this.name = name;
            this.type = type;
            this.celsius = celsius;
            this.status = status;
        }
    }

    private static final class Snap {
        final long ms;
        /** {@code uptimeMillis}: stands still while the phone sleeps. */
        final long upMs;
        final Map<Integer, Long> ticks;
        final long busy;
        final int online;

        Snap(long ms, long upMs, Map<Integer, Long> ticks, long busy, int online) {
            this.ms = ms;
            this.upMs = upMs;
            this.ticks = ticks;
            this.busy = busy;
            this.online = online;
        }
    }

    private final ArrayDeque<Snap> mSnaps = new ArrayDeque<>();
    /** Per policy: {elapsed ms, scaling_max_freq} readings of the last {@link #CAP_WINDOW_MS}. */
    private final Map<String, ArrayDeque<long[]>> mCapHistory = new HashMap<>();
    private static final long CAP_WINDOW_MS = 30_000L;
    /** Readings a median needs before it may teach the standing limit. */
    private static final int CAP_MIN_SAMPLES = 5;
    /** A median this far below the standing limit is throttling (5 %). */
    static final double THROTTLE_RATIO = 0.95;
    private int mCores;
    @NonNull
    private List<Policy> mPolicies = Collections.emptyList();
    /** {workingset_refault(_file), pgmajfault}, -1 when unread. */
    private final long[] mVm = {-1, -1};

    // Wallpaper and overlays: slow, cached.
    private static final long WALLPAPER_TTL_MS = 60_000L;
    private static final long OVERLAY_TTL_MS = 30_000L;
    private long mWallpaperMs;
    @Nullable
    private String mWallpaperPkg;
    private long mOverlayMs;
    @NonNull
    private Map<String, Integer> mOverlays = Collections.emptyMap();

    /** Parses the lines after {@link #SYSTEM_SECTION} and records one sample with the per-pid ticks. */
    void addSample(@NonNull Map<Integer, Long> ticks, @NonNull List<String> systemLines) {
        List<String> statLines = new ArrayList<>();
        List<Policy> policies = new ArrayList<>();
        long refault = -1, majflt = -1;
        int section = 0;  // 0 = /proc/stat, 1 = freq, 2 = vmstat
        for (String line : systemLines) {
            if (line.startsWith("@@FREQ@@")) {
                section = 1;
                continue;
            }
            if (line.startsWith("@@VM@@")) {
                section = 2;
                continue;
            }
            String[] f = line.trim().split("\\s+");
            if (section == 0) {
                statLines.add(line);
            } else if (section == 1) {
                if (f.length < 4) continue;
                StringBuilder cpus = new StringBuilder();
                for (int i = 4; i < f.length; i++) cpus.append(i > 4 ? " " : "").append(f[i]);
                policies.add(new Policy(f[0], parse(f[1]), parse(f[2]), parse(f[3]), cpus.toString()));
            } else {
                if (f.length < 2) continue;
                if (f[0].startsWith("workingset_refault")) {
                    // Newer kernels split it: _anon and _file. Old ones have the plain name only.
                    if (f[0].equals("workingset_refault_file") || f[0].equals("workingset_refault")) {
                        refault = parse(f[1]);
                    }
                } else if (f[0].equals("pgmajfault")) {
                    majflt = parse(f[1]);
                }
            }
        }
        long[] stat = parseStat(statLines);
        long busy = stat != null ? stat[0] : -1;
        int cores = stat != null ? (int) stat[1] : 0;
        if (cores > 0) mCores = Math.max(mCores, cores);  // offline cores drop out of /proc/stat
        if (!policies.isEmpty()) {
            long t = SystemClock.elapsedRealtime();
            for (Policy p : policies) {
                ArrayDeque<long[]> h = mCapHistory.get(p.name);
                if (h == null) {
                    h = new ArrayDeque<>();
                    mCapHistory.put(p.name, h);
                }
                h.addLast(new long[]{t, p.instantKHz});
                while (!h.isEmpty() && t - h.peekFirst()[0] > CAP_WINDOW_MS) h.removeFirst();
                long[] caps = new long[h.size()];
                int i = 0;
                for (long[] e : h) caps[i++] = e[1];
                java.util.Arrays.sort(caps);
                p.maxKHz = caps[caps.length / 2];
                p.capSamples = caps.length;
            }
            mPolicies = policies;
        }
        mVm[0] = refault;
        mVm[1] = majflt;
        long now = SystemClock.elapsedRealtime();
        mSnaps.addLast(new Snap(now, SystemClock.uptimeMillis(), ticks, busy, cores));
        // Keep the newest sample at or beyond the window's start, so the average spans the full window.
        while (mSnaps.size() > 2) {
            Iterator<Snap> it = mSnaps.iterator();
            it.next();
            Snap second = it.next();
            if (now - second.ms >= WINDOW_MS) mSnaps.removeFirst();
            else break;
        }
    }

    /**
     * Fork (白い熊, 2026-12-30): {busy jiffies summed over the cores, cores online} from the
     * {@code cpu…} lines of {@code /proc/stat}, or null. Busy = user, nice, system, irq, softirq and
     * steal. The idle and iowait columns are left out on purpose: see {@link #busyCores}.
     */
    @Nullable
    static long[] parseStat(@NonNull List<String> lines) {
        long busy = -1;
        int online = 0;
        for (String line : lines) {
            String[] f = line.trim().split("\\s+");
            if (f.length < 5 || !f[0].startsWith("cpu")) continue;
            if (!f[0].equals("cpu")) {
                online++;
                continue;
            }
            busy = 0;
            for (int i = 1; i < f.length && i <= 8; i++) {
                if (i != 4 && i != 5) busy += parse(f[i]);
            }
        }
        return busy < 0 || online == 0 ? null : new long[]{busy, online};
    }

    /**
     * Fork (白い熊, 2026-12-30): busy cores = busy time ÷ time awake. <b>Never divide by busy + idle:</b>
     * at every suspend the kernel takes all cores but cpu0 offline, and their idle counters restart
     * from zero (Mate XT, kernel 5.10). The idle time then goes missing from the total, and a phone
     * that slept between two samples read 5.94 busy cores with half a core at work.
     */
    static double busyCores(long busyJiffies, long awakeMs, int online) {
        if (awakeMs < MIN_AWAKE_MS || online <= 0) return Double.NaN;
        return Math.min(online, Math.max(0, busyJiffies) * 1000.0 / CLK_TCK / awakeMs);
    }

    /** Less awake time than this between two samples gives no figure (a jiffy is 10 ms). */
    private static final long MIN_AWAKE_MS = 500L;

    private static long parse(String s) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Per-cent of one core over the window (oldest sample that knew the pid → now); NaN until two samples. */
    double avgPercent(int pid) {
        Snap last = mSnaps.peekLast();
        if (last == null) return Double.NaN;
        Long cur = last.ticks.get(pid);
        if (cur == null) return Double.NaN;
        for (Snap s : mSnaps) {
            if (s == last) break;
            Long old = s.ticks.get(pid);
            if (old == null) continue;
            double dt = (last.ms - s.ms) / 1000.0;
            if (dt < 0.5) return Double.NaN;
            return 100.0 * Math.max(0, cur - old) / CLK_TCK / dt;
        }
        return Double.NaN;
    }

    /** Busy cores averaged over the window, or NaN. */
    double busyCoresAvg() {
        Snap first = mSnaps.peekFirst(), last = mSnaps.peekLast();
        return busyCores(first, last);
    }

    /** Seconds the average covers (0 until two samples). */
    double windowSec() {
        Snap first = mSnaps.peekFirst(), last = mSnaps.peekLast();
        return first == null || last == null || first == last ? 0 : (last.ms - first.ms) / 1000.0;
    }

    private double busyCores(@Nullable Snap a, @Nullable Snap b) {
        if (a == null || b == null || a == b || a.busy < 0 || b.busy < 0) return Double.NaN;
        int online = Math.max(1, b.online > 0 ? b.online : mCores);
        return busyCores(b.busy - a.busy, b.upMs - a.upMs, online);
    }

    /** Cores online in the last sample (the phone switches some off when idle), else the most seen. */
    int cores() {
        Snap last = mSnaps.peekLast();
        return last != null && last.online > 0 ? last.online : mCores;
    }

    private static final String LIMITS_PREF = "shiroikuma_cpu_limits";

    /** Device-local: the standing limits belong to this phone (SettingsBackupManager.EXCLUDED_PREFS). */
    public static final String PREF_FILE = LIMITS_PREF;

    /**
     * Fork (白い熊, 2026-12-13): learn the standing limits — while the thermal status is 0, the highest
     * cap seen per cluster is kept (keyed with the hardware maximum, so another kernel starts over) —
     * and attach them to the current policies.
     */
    void updateStanding(@NonNull Context ctx, int thermalStatus) {
        if (mPolicies.isEmpty()) return;
        android.content.SharedPreferences sp = ctx.getSharedPreferences(LIMITS_PREF, Context.MODE_PRIVATE);
        android.content.SharedPreferences.Editor ed = null;
        // Fork (+154): the limits +149–+153 learned came from single readings and may be boosts
        // (2.18 GHz); they are dropped once and learned again from medians ("cap2_").
        boolean reset = !sp.getBoolean("median_v2", false);
        if (reset) ed = sp.edit().clear().putBoolean("median_v2", true);
        for (Policy p : mPolicies) {
            String key = "cap2_" + p.name + "_" + p.hwMaxKHz;
            long known = reset ? -1 : sp.getLong(key, -1);
            if (thermalStatus == 0 && p.capSamples >= CAP_MIN_SAMPLES && p.maxKHz > known) {
                known = p.maxKHz;
                if (ed == null) ed = sp.edit();
                ed.putLong(key, known);
            }
            p.standingKHz = known;
            p.standingConfirmed = known > 0;
        }
        if (ed != null) ed.apply();
    }

    /** The cluster capped furthest below its standing limit, or null when none is. */
    @Nullable
    Policy mostThrottled() {
        Policy worst = null;
        for (Policy p : mPolicies) {
            if (!p.standingConfirmed || p.throttleRatio() >= THROTTLE_RATIO) continue;
            if (worst == null || p.throttleRatio() < worst.throttleRatio()) worst = p;
        }
        return worst;
    }

    // "Temperature{mValue=39.0, mType=0, mName=cluster2, mStatus=0}"
    private static final Pattern TEMP = Pattern.compile(
            "mValue=([-\\d.]+), mType=(-?\\d+), mName=([^,]+), mStatus=(-?\\d+)");
    // "{.type = CPU, .name = cluster0, .hotThrottlingThresholds = [55.0, 65.0, …, NaN], …"
    private static final Pattern THRESH = Pattern.compile(
            "\\.name = ([^,]+), \\.hotThrottlingThresholds = \\[([^\\]]*)\\]");

    /**
     * Fork (白い熊, 2026-12-13): every thermal-HAL sensor now, with the temperatures at which it
     * throttles — read through the shell (the app gets only the overall status). Worker thread only.
     */
    @NonNull
    static List<Sensor> readSensors() {
        List<Sensor> out = new ArrayList<>();
        try {
            Runner.Result r = Runner.runCommand("dumpsys thermalservice 2>/dev/null");
            if (r == null) return out;
            boolean current = false;
            Map<String, String> thresholds = new HashMap<>();
            Map<String, Double> firsts = new HashMap<>();
            for (String line : r.getOutputAsList()) {
                String t = line.trim();
                if (t.startsWith("Current temperatures from HAL")) {
                    current = true;
                    continue;
                }
                if (current && !t.startsWith("Temperature{")) current = false;
                if (current) {
                    Matcher m = TEMP.matcher(t);
                    if (m.find()) {
                        try {
                            out.add(new Sensor(m.group(3), Integer.parseInt(m.group(2)),
                                    Double.parseDouble(m.group(1)), Integer.parseInt(m.group(4))));
                        } catch (NumberFormatException ignore) {
                        }
                    }
                    continue;
                }
                Matcher th = THRESH.matcher(t);
                if (th.find()) {
                    StringBuilder sb = new StringBuilder();
                    double first = Double.NaN;
                    for (String v : th.group(2).split(",")) {
                        v = v.trim();
                        if (v.isEmpty() || v.equals("NaN")) continue;
                        if (Double.isNaN(first)) {
                            try {
                                first = Double.parseDouble(v);
                            } catch (NumberFormatException ignore) {
                            }
                        }
                        if (v.endsWith(".0")) v = v.substring(0, v.length() - 2);
                        if (sb.length() > 0) sb.append(" / ");
                        sb.append(v);
                    }
                    thresholds.put(th.group(1).trim(), sb.toString());
                    firsts.put(th.group(1).trim(), first);
                }
            }
            for (Sensor s : out) {
                s.thresholds = thresholds.get(s.name);
                Double first = firsts.get(s.name);
                if (first != null) s.firstThreshold = first;
            }
        } catch (Throwable ignore) {
        }
        return out;
    }

    @NonNull
    List<Policy> policies() {
        return mPolicies;
    }

    @NonNull
    long[] vmstat() {
        return new long[]{mVm[0], mVm[1]};
    }

    /** The policy furthest below its hardware maximum, or null when none is read. */
    @Nullable
    Policy mostCapped() {
        Policy worst = null;
        for (Policy p : mPolicies) {
            if (p.hwMaxKHz <= 0) continue;
            if (worst == null || p.ratio() < worst.ratio()
                    || (p.ratio() == worst.ratio() && p.hwMaxKHz > worst.hwMaxKHz)) worst = p;
        }
        return worst;
    }

    private static final long SENSORS_TTL_MS = 30_000L;
    private long mSensorsMs;
    @NonNull
    private List<Sensor> mSensors = Collections.emptyList();

    /**
     * Fork (白い熊, 2026-12-13): the sensors for the Heat tile — every 30 s while the phone is above
     * thermal status 0, every 2 minutes otherwise. Load thread only.
     */
    @NonNull
    List<Sensor> sensors(int thermalStatus) {
        long now = SystemClock.elapsedRealtime();
        long ttl = thermalStatus > 0 ? SENSORS_TTL_MS : 4 * SENSORS_TTL_MS;
        if (mSensorsMs == 0 || now - mSensorsMs >= ttl) {
            mSensors = readSensors();
            mSensorsMs = now;
        }
        return mSensors;
    }

    /** The sensor nearest to (or furthest past) its throttling threshold, or null. */
    @Nullable
    static Sensor hottest(@NonNull List<Sensor> sensors) {
        Sensor best = null;
        for (Sensor s : sensors) {
            double r = s.heatRatio();
            if (Double.isNaN(r)) continue;
            if (best == null || r > best.heatRatio()) best = s;
        }
        return best;
    }

    /** {used, total} bytes of the data partition. */
    @NonNull
    static long[] storage() {
        try {
            StatFs st = new StatFs(Environment.getDataDirectory().getPath());
            long total = st.getTotalBytes();
            return new long[]{total - st.getAvailableBytes(), total};
        } catch (Throwable t) {
            return new long[]{-1, -1};
        }
    }

    /** The live wallpaper's package, or null for a still image. Cached {@link #WALLPAPER_TTL_MS}. */
    @Nullable
    String wallpaperPackage(@NonNull Context ctx) {
        long now = SystemClock.elapsedRealtime();
        if (mWallpaperMs != 0 && now - mWallpaperMs < WALLPAPER_TTL_MS) return mWallpaperPkg;
        mWallpaperMs = now;
        String pkg = null;
        boolean known = false;
        try {
            WallpaperInfo wi = WallpaperManager.getInstance(ctx).getWallpaperInfo();
            known = true;  // null = a still image
            if (wi != null) pkg = wi.getPackageName();
        } catch (Throwable ignore) {
        }
        if (!known) {
            // Fallback through the shell: "mWallpaperComponent=ComponentInfo{pkg/cls}".
            try {
                Runner.Result r = Runner.runCommand("dumpsys wallpaper 2>/dev/null | grep -m1 mWallpaperComponent");
                if (r != null) {
                    Matcher m = Pattern.compile("ComponentInfo\\{([^/}]+)/").matcher(r.getOutput());
                    if (m.find() && !"com.android.systemui".equals(m.group(1))) pkg = m.group(1);
                }
            } catch (Throwable ignore) {
            }
        }
        mWallpaperPkg = pkg;
        return pkg;
    }

    /**
     * Overlay windows with a surface, by owning package — what keeps the compositor busy besides the
     * wallpaper. {@code dumpsys window windows} is heavy for system_server, so it runs only when the
     * compositor is busy, at most every {@link #OVERLAY_TTL_MS}.
     */
    @NonNull
    Map<String, Integer> overlays(boolean compositorBusy) {
        long now = SystemClock.elapsedRealtime();
        if (!compositorBusy) return mOverlays;
        if (mOverlayMs != 0 && now - mOverlayMs < OVERLAY_TTL_MS) return mOverlays;
        mOverlayMs = now;
        Map<String, Integer> out = new HashMap<>();
        try {
            Runner.Result r = Runner.runCommand("dumpsys window windows 2>/dev/null");
            if (r != null) {
                String pkg = null;
                boolean overlay = false, surface = false;
                for (String line : r.getOutputAsList()) {
                    String t = line.trim();
                    if (t.startsWith("Window #")) {
                        count(out, pkg, overlay, surface);
                        pkg = null;
                        overlay = false;
                        surface = false;
                        continue;
                    }
                    int i = t.indexOf(" package=");
                    if (i >= 0 && pkg == null) {
                        int e = t.indexOf(' ', i + 9);
                        pkg = e < 0 ? t.substring(i + 9) : t.substring(i + 9, e);
                    }
                    if (t.contains("ty=APPLICATION_OVERLAY") || t.contains("ty=2038")) overlay = true;
                    if (t.contains("mHasSurface=true")) surface = true;
                }
                count(out, pkg, overlay, surface);
            }
        } catch (Throwable ignore) {
        }
        mOverlays = out;
        return out;
    }

    private static void count(@NonNull Map<String, Integer> out, @Nullable String pkg, boolean overlay, boolean surface) {
        if (pkg == null || !overlay || !surface) return;
        Integer n = out.get(pkg);
        out.put(pkg, n == null ? 1 : n + 1);
    }
}
