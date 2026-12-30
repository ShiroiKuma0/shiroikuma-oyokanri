// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.processreaper;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.util.SparseIntArray;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.diag.ForkDiag;
import io.github.muntashirakon.AppManager.runner.Runner;

/**
 * Fork (白い熊, 2026-12-27): the heavy-load watch. On 2026-12-27 at 22:02 six of twelve cores were
 * busy and a CPU cluster stood at 81 °C; eleven minutes later 1.1 cores were busy and the cluster
 * at 35 °C — and nothing had recorded what the burst was, because the monitor is only a picture of
 * now (and its list was unreadable that evening). This catches a burst while the monitor is
 * closed: the background watch ({@link ForkWatchService}) ticks it every {@link #TICK_MS}.
 *
 * <p><b>An episode</b> opens when more than {@link #BUSY_CORES} cores have been busy without a
 * break for {@link #LASTING_MS}, or a CPU sensor reads {@link #HOT_CPU_C} °C or more; it closes
 * after two quiet ticks. While it is open the ten busiest processes and threads, the temperatures
 * and the app on top are captured (at its start, then once a minute) into the diagnostics kind
 * {@code load}, and one notification names the busiest app.
 *
 * <p><b>Cost.</b> A tick is one shell read of {@code /proc/stat} (the app itself cannot read it on
 * this phone); the thermal dump is read once a minute, or with every tick while the phone is busy
 * or hot; {@code top} runs only inside an episode. With no privileged shell the read returns
 * nothing and the watch does nothing — it never fails the service.
 *
 * <p><b>Why not the thermal status:</b> the platform's status follows the CPU clusters, which
 * jump from 35 to 80 °C and back within seconds. A single hot reading opens a record (cheap), but
 * the notification needs lasting load, two hot readings in a row, or a warm casing.
 */
public final class LoadWatch {
    static final long TICK_MS = 15_000L;
    static final double BUSY_CORES = 3.0;
    static final long LASTING_MS = 30_000L;
    static final double HOT_CPU_C = 75.0;
    /** The casing's own throttling level from which the notification speaks (40 °C on the Mate XT). */
    static final int SKIN_WARN_STATUS = 2;
    private static final long THERMAL_QUIET_MS = 60_000L;
    private static final long CAPTURE_GAP_MS = 60_000L;
    private static final long NOTIFY_GAP_MS = 15 * 60_000L;
    /** Two samples further apart than this (the phone slept) say nothing about "without a break". */
    private static final long MAX_SAMPLE_GAP_MS = 60_000L;
    /** More sleep than this between two samples is a break (less is the reading's own jitter). */
    private static final long SLEPT_MS = 500L;
    private static final int TOP_ROWS = 10;

    private static final String KEY_WARN = "load_warn";

    private static final LoadWatch INSTANCE = new LoadWatch();

    @NonNull
    public static LoadWatch get() {
        return INSTANCE;
    }

    private LoadWatch() {}

    /** The notification's switch; on by default — it speaks only while the background watch runs. */
    public static boolean isWarnOn(@NonNull Context ctx) {
        return sp(ctx).getBoolean(KEY_WARN, true);
    }

    public static void setWarnOn(@NonNull Context ctx, boolean on) {
        sp(ctx).edit().putBoolean(KEY_WARN, on).apply();
    }

    @NonNull
    private static SharedPreferences sp(@NonNull Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(ForkDiag.PREF_FILE, Context.MODE_PRIVATE);
    }

    /** True when either the recording or the notification wants the ticks. */
    public static boolean wanted(@NonNull Context ctx) {
        return isWarnOn(ctx) || ForkDiag.isOn(ctx, ForkDiag.KIND_LOAD);
    }

    /** What the service shows: a ready title and text. */
    public static final class Alert {
        @NonNull
        public final String title;
        @NonNull
        public final String text;

        Alert(@NonNull String title, @NonNull String text) {
            this.title = title;
            this.text = text;
        }
    }

    private static final class Proc {
        final double pct;
        @NonNull
        final String name;
        /** The app a sandboxed process works for, or null when it is its own (or unknown). */
        @Nullable
        final String owner;

        Proc(double pct, @NonNull String name, @Nullable String owner) {
            this.pct = pct;
            this.name = name;
            this.owner = owner;
        }
    }

    // ---- State: guarded by the lock of tick() -----------------------------------

    private final Meter mMeter = new Meter();
    private long mThermalMs;
    @NonNull
    private List<CpuLoad.Sensor> mSensors = new ArrayList<>();
    private boolean mPrevHot;
    private boolean mOpen;
    private long mOpenMs;
    private int mQuietTicks;
    private long mCaptureMs;
    private long mNotifyMs;
    private boolean mNotifiedThisEpisode;
    private double mPeakCores, mPeakCelsius;

    /**
     * One tick. Worker thread only (it runs shell commands, and {@code top} for six seconds when
     * an episode opens). Returns the notification to show, or null.
     */
    @Nullable
    public synchronized Alert tick(@NonNull Context context) {
        final Context ctx = context.getApplicationContext();

        // 1. Busy cores since the last tick.
        long[] stat = readStat();  // {busy, online}
        if (stat == null) return null;  // no privileged shell: nothing to judge by
        long now = SystemClock.elapsedRealtime();
        mMeter.add(stat[0], (int) stat[1], now, SystemClock.uptimeMillis());
        double cores = mMeter.cores;
        boolean busyNow = mMeter.busyNow, heavy = mMeter.heavy;

        // 2. Temperatures: once a minute, or with every tick while something is up.
        int status = SystemHealth.readThermalStatus(ctx);
        if (mThermalMs == 0 || now - mThermalMs >= THERMAL_QUIET_MS || busyNow || status > 0 || mOpen) {
            mSensors = CpuLoad.readSensors();
            mThermalMs = now;
        }
        CpuLoad.Sensor cpu = null, skin = null;
        for (CpuLoad.Sensor se : mSensors) {
            if (se.type == 0 && (cpu == null || se.celsius > cpu.celsius)) cpu = se;
            if (se.type == 3 && (skin == null || se.celsius > skin.celsius)) skin = se;
        }
        boolean fresh = mThermalMs == now;
        boolean hot = fresh && cpu != null && cpu.celsius >= HOT_CPU_C;
        boolean hotLasting = (hot && mPrevHot) || (skin != null && skin.status >= SKIN_WARN_STATUS);
        if (fresh) mPrevHot = hot;

        // 3. The episode.
        boolean trigger = heavy || hot || (skin != null && skin.status >= SKIN_WARN_STATUS);
        boolean record = ForkDiag.isOn(ctx, ForkDiag.KIND_LOAD);
        String figures = figures(ctx, cores, (int) stat[1], status, cpu, skin)
                + " busyMs=" + mMeter.busyMs + " awakeMs=" + mMeter.awakeMs + " sleptMs=" + mMeter.sleptMs;
        if (!mOpen) {
            if (!trigger) return null;
            mOpen = true;
            mOpenMs = now;
            mQuietTicks = 0;
            mCaptureMs = 0;
            mNotifiedThisEpisode = false;
            mPeakCores = 0;
            mPeakCelsius = 0;
            if (record) {
                ForkDiag.write(ctx, ForkDiag.KIND_LOAD, "episode-start why=" + (heavy ? "cores" : hot ? "cpu-temp" : "casing")
                        + figures);
            }
        } else if (!trigger && !busyNow) {
            if (++mQuietTicks >= 2) {
                mOpen = false;
                if (record) {
                    ForkDiag.write(ctx, ForkDiag.KIND_LOAD, String.format(Locale.US,
                            "episode-end durS=%d peakCores=%.1f peakC=%.1f", (now - mOpenMs) / 1000L,
                            mPeakCores, mPeakCelsius) + figures);
                }
                return null;
            }
        } else {
            mQuietTicks = 0;
        }
        if (!Double.isNaN(cores)) mPeakCores = Math.max(mPeakCores, cores);
        if (cpu != null) mPeakCelsius = Math.max(mPeakCelsius, cpu.celsius);

        // 4. Who it is: at the start, then once a minute; and whenever a notification is due.
        boolean notifyDue = isWarnOn(ctx) && !mNotifiedThisEpisode && (heavy || hotLasting)
                && (mNotifyMs == 0 || now - mNotifyMs >= NOTIFY_GAP_MS);
        boolean captureDue = (record || notifyDue) && (mCaptureMs == 0 || now - mCaptureMs >= CAPTURE_GAP_MS);
        if (!captureDue) {
            if (record) ForkDiag.write(ctx, ForkDiag.KIND_LOAD, "sample" + figures);
            return null;
        }
        mCaptureMs = now;
        List<Proc> procs = capture(ctx, record, figures);
        if (!notifyDue) return null;
        mNotifiedThisEpisode = true;
        mNotifyMs = now;
        StringBuilder who = new StringBuilder();
        PackageManager pm = ctx.getPackageManager();
        for (int i = 0; i < procs.size() && i < 3; i++) {
            if (who.length() > 0) who.append(ctx.getString(R.string.load_watch_joiner));
            who.append(ctx.getString(R.string.load_watch_proc, label(ctx, pm, procs.get(i)),
                    String.format(Locale.US, "%.0f", procs.get(i).pct)));
        }
        String what;
        if (heavy) {
            what = ctx.getString(R.string.load_watch_text_cores, String.format(Locale.US, "%.1f", cores),
                    (int) stat[1], (now - mMeter.busySinceMs) / 1000L);
        } else {
            CpuLoad.Sensor named = skin != null && skin.status >= SKIN_WARN_STATUS ? skin : cpu;
            what = ctx.getString(R.string.load_watch_text_heat, named != null ? named.name : "?",
                    String.format(Locale.US, "%.0f", named != null ? named.celsius : 0.0));
        }
        if (who.length() > 0) what += " " + ctx.getString(R.string.load_watch_text_busiest, who);
        return new Alert(ctx.getString(heavy ? R.string.load_watch_title_cores : R.string.load_watch_title_heat), what);
    }

    /** {busy jiffies, cores online} from the shell, or null. */
    @Nullable
    private static long[] readStat() {
        try {
            Runner.Result r = Runner.runCommand("grep '^cpu' /proc/stat 2>/dev/null");
            return r == null ? null : CpuLoad.parseStat(r.getOutputAsList());
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Fork (白い熊, 2026-12-30): turns the samples into busy cores and "how long without a break".
     * Both clocks are needed: the load is measured against the time awake, and a phone that slept
     * between two samples was not busy without a break, so the count starts again.
     */
    @VisibleForTesting
    static final class Meter {
        private boolean mHasPrev;
        private long mPrevBusy, mPrevElapsedMs, mPrevUpMs;
        /** Since when the cores are busy without a break (elapsed ms), 0 = they are not. */
        long busySinceMs;
        /** Busy cores since the sample before; NaN when there is nothing to compare with. */
        double cores = Double.NaN;
        boolean busyNow, heavy;
        /** Since the sample before: core time worked, time awake, time asleep; -1 = unknown. */
        long busyMs = -1, awakeMs = -1, sleptMs = -1;

        void add(long busyJiffies, int online, long elapsedMs, long upMs) {
            cores = Double.NaN;
            busyMs = awakeMs = sleptMs = -1;
            if (mHasPrev) {
                busyMs = (busyJiffies - mPrevBusy) * 1000L / CpuLoad.CLK_TCK;
                awakeMs = upMs - mPrevUpMs;
                sleptMs = Math.max(0, elapsedMs - mPrevElapsedMs - awakeMs);
                if (elapsedMs - mPrevElapsedMs <= MAX_SAMPLE_GAP_MS) {
                    cores = CpuLoad.busyCores(busyJiffies - mPrevBusy, awakeMs, online);
                }
            }
            mHasPrev = true;
            mPrevBusy = busyJiffies;
            mPrevElapsedMs = elapsedMs;
            mPrevUpMs = upMs;
            busyNow = !Double.isNaN(cores) && cores >= BUSY_CORES;
            if (!busyNow) busySinceMs = 0;
            else if (sleptMs > SLEPT_MS) busySinceMs = elapsedMs;
            else if (busySinceMs == 0) busySinceMs = elapsedMs - TICK_MS;  // the sample covers the tick before it
            heavy = busyNow && elapsedMs - busySinceMs >= LASTING_MS;
        }
    }

    /** The figures every line carries, as {@code key=value} tokens. Never rename one. */
    @NonNull
    private static String figures(@NonNull Context ctx, double cores, int online, int status,
                                  @Nullable CpuLoad.Sensor cpu, @Nullable CpuLoad.Sensor skin) {
        StringBuilder sb = new StringBuilder();
        sb.append(" cores=").append(Double.isNaN(cores) ? "?" : String.format(Locale.US, "%.2f", cores));
        sb.append(" online=").append(online).append(" thermal=").append(status);
        if (cpu != null) sb.append(" cpuC=").append(cpu.celsius).append(" cpuSensor=").append(cpu.name);
        if (skin != null) sb.append(" skinC=").append(skin.celsius);
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            if (pm != null) sb.append(" screen=").append(pm.isInteractive() ? 1 : 0);
            Intent b = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                sb.append(" charging=").append(b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0 ? 1 : 0);
                sb.append(" batteryC=").append(b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0);
            }
        } catch (Throwable ignore) {
        }
        return sb.toString();
    }

    private static final Pattern RESUMED = Pattern.compile("ResumedActivity: ActivityRecord\\{\\S+ \\S+ ([^/\\s]+)/");

    /**
     * The busiest processes and threads over three seconds, and the app on top; written to the
     * recording when it is on. Returns the processes, busiest first, without our own {@code top}.
     */
    @NonNull
    private static List<Proc> capture(@NonNull Context ctx, boolean record, @NonNull String figures) {
        List<Proc> procs = new ArrayList<>();
        try {
            // Two iterations: the first of a batch top is its start-up, the second the 3 s after it.
            // The owners are read before and after: a renderer may start or end in between.
            Runner.Result r = Runner.runCommand(OWNERS_CMD + "; echo \"@@FROM@@ $(date +%T)\";"
                            + " top -b -n 2 -d 3 -m " + (TOP_ROWS + 2) + " -o PID,USER,%CPU,RES,TIME+,ARGS -s 3 2>/dev/null;"
                            + " echo @@THREADS@@; echo \"@@TO@@ $(date +%T)\"; dumpsys power 2>/dev/null | grep -m1 mWakefulness=;"
                            + " top -H -b -n 2 -d 3 -m " + (TOP_ROWS + 2) + " -o PID,TID,USER,%CPU,CMD,NAME -s 4 2>/dev/null;"
                            + " echo @@TOP@@; dumpsys activity activities 2>/dev/null | grep ResumedActivity; "
                            + OWNERS_CMD);
            if (r == null) return procs;
            List<String> out = r.getOutputAsList();
            int threads = out.indexOf("@@THREADS@@"), top = out.indexOf("@@TOP@@");
            if (threads < 0 || top < threads) return procs;
            String fg = null;
            for (String line : out.subList(top + 1, out.size())) {
                Matcher m = RESUMED.matcher(line);
                if (m.find()) {
                    fg = m.group(1);
                    break;
                }
            }
            if (record) ForkDiag.write(ctx, ForkDiag.KIND_LOAD, "capture fg=" + (fg != null ? fg : "?") + figures
                    + listSpan(out));
            SparseIntArray ownerUids = parseOwners(out);
            PackageManager pm = ctx.getPackageManager();
            int n = 0;
            for (String line : lastBlock(out.subList(0, threads))) {
                String[] f = line.trim().split("\\s+", 6);
                if (f.length < 6 || f[5].startsWith("top ")) continue;
                if (++n > TOP_ROWS) break;
                String name = f[5].split("\\s+")[0];
                String owner = null;
                try {
                    owner = owner(pm, ownerUids.get(Integer.parseInt(f[0]), -1), name);
                } catch (NumberFormatException ignore) {
                }
                if (record) {
                    ForkDiag.write(ctx, ForkDiag.KIND_LOAD, "proc pid=" + f[0] + " user=" + f[1] + " pct=" + f[2]
                            + " res=" + f[3] + " time=" + f[4] + (owner != null ? " owner=" + owner : "") + " name=" + f[5]);
                }
                try {
                    procs.add(new Proc(Double.parseDouble(f[2]), name, owner));
                } catch (NumberFormatException ignore) {
                }
            }
            n = 0;
            for (String line : lastBlock(out.subList(threads + 1, top))) {
                String t = line.trim().replaceAll("\\s+", " ");
                if (t.isEmpty() || t.endsWith(" top")) continue;
                if (++n > TOP_ROWS) break;
                // PID TID USER %CPU, then the thread's name and the process's — either may hold spaces.
                if (record) ForkDiag.write(ctx, ForkDiag.KIND_LOAD, "thread " + t);
            }
        } catch (Throwable ignore) {
        }
        return procs;
    }

    /**
     * Fork (白い熊, 2026-12-30): when the process list was measured and whether the screen was on at its
     * end. The figures before it are up to 15 s older: they are the tick's, the list is taken after it.
     */
    @VisibleForTesting
    @NonNull
    static String listSpan(@NonNull List<String> out) {
        String from = "?", to = "?", screen = "?";
        for (String line : out) {
            String t = line.trim();
            if (t.startsWith("@@FROM@@ ")) from = t.substring(9);
            else if (t.startsWith("@@TO@@ ")) to = t.substring(7);
            else if (t.startsWith("mWakefulness=")) {
                String w = t.substring(13);
                screen = w.startsWith("Awake") || w.startsWith("Dreaming") ? "1" : "0";
            }
        }
        return " listFrom=" + from + " listTo=" + to + " listScreen=" + screen;
    }

    /**
     * Fork (白い熊, 2026-12-30): whose sandboxed process it is. A WebView renderer runs as
     * {@code com.huawei.webview:sandboxed_process0…} under a throw-away uid, so "Huawei WebView 200 %"
     * hid that 記事 was the app at work. The activity manager's process records carry the owner's uid:
     * {@code *APP* UID 99971 ProcessRecord{c230d0b 29352:com.huawei.webview:…/u0a366i971}} — user 0,
     * app 366, isolated 971. (60 ms on the Mate XT.)
     */
    private static final String OWNERS_CMD = "dumpsys activity processes 2>/dev/null | grep -E 'ProcessRecord\\{.*/u[0-9]+a[0-9]+i[0-9]+\\}'";
    private static final Pattern ISOLATED = Pattern.compile("ProcessRecord\\{\\S+ (\\d+):\\S+/u(\\d+)a(\\d+)i\\d+\\}");

    /** pid of an isolated process → the uid of the app it belongs to; other lines are passed over. */
    @VisibleForTesting
    @NonNull
    static SparseIntArray parseOwners(@NonNull List<String> lines) {
        SparseIntArray owners = new SparseIntArray();
        for (String line : lines) {
            Matcher m = ISOLATED.matcher(line);
            if (!m.find()) continue;
            try {
                owners.put(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)) * 100_000
                        + Process.FIRST_APPLICATION_UID + Integer.parseInt(m.group(3)));
            } catch (NumberFormatException ignore) {
            }
        }
        return owners;
    }

    /** The package behind {@code uid} when it is another one than the process is named after. */
    @Nullable
    private static String owner(@NonNull PackageManager pm, int uid, @NonNull String name) {
        if (uid < 0) return null;
        String[] pkgs = pm.getPackagesForUid(uid);
        if (pkgs == null || pkgs.length == 0) return null;
        int colon = name.indexOf(':');
        String own = colon > 0 ? name.substring(0, colon) : name;
        for (String pkg : pkgs) {
            if (pkg.equals(own)) return null;
        }
        return pkgs[0];
    }

    /** "白い熊 記事 (WebView)" for a process working for another app, else the process's own label. */
    @NonNull
    private static String label(@NonNull Context ctx, @NonNull PackageManager pm, @NonNull Proc p) {
        if (p.owner == null) return label(pm, p.name);
        String part = p.name.toLowerCase(Locale.ROOT).contains("webview") ? "WebView" : label(pm, p.name);
        return ctx.getString(R.string.load_watch_owned, label(pm, p.owner), part);
    }

    /** The rows under the last header line ("PID …") of a batch top's output. */
    @NonNull
    private static List<String> lastBlock(@NonNull List<String> lines) {
        int header = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).trim().startsWith("PID ")) header = i;
        }
        return header < 0 ? new ArrayList<>() : lines.subList(header + 1, lines.size());
    }

    /** "shiroikuma.jiyusagyoban:remote" → the app's label; a native process → its file name. */
    @NonNull
    private static String label(@NonNull PackageManager pm, @NonNull String name) {
        String pkg = name;
        int colon = pkg.indexOf(':');
        if (colon > 0) pkg = pkg.substring(0, colon);
        if (!pkg.startsWith("/") && !pkg.startsWith("[")) {
            try {
                // A frozen (hidden) app resolves only with these flags.
                ApplicationInfo ai = pm.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES
                        | PackageManager.MATCH_DISABLED_COMPONENTS);
                CharSequence l = pm.getApplicationLabel(ai);
                if (l.length() > 0) return l.toString();
            } catch (Throwable ignore) {
            }
        }
        int slash = name.lastIndexOf('/');
        return slash >= 0 && slash < name.length() - 1 ? name.substring(slash + 1) : name;
    }
}
