// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.processreaper;

import android.app.Application;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Process;
import android.os.SystemClock;
import android.os.UserHandleHidden;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.util.Pair;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.runner.Runner;
import io.github.muntashirakon.AppManager.runningapps.AppProcessItem;
import io.github.muntashirakon.AppManager.runningapps.ProcessItem;
import io.github.muntashirakon.AppManager.runningapps.ProcessParser;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;

public class ProcessMonitorViewModel extends AndroidViewModel {
    public static final int SORT_RAM = 0;
    public static final int SORT_CPU = 1;
    // Fork (白い熊, 2026-12-13): the long-term ranking — each process's CPU time divided by its age,
    // the "busy all the time" view (the Matrix wallpaper: 439 min of CPU in 13.8 days).
    public static final int SORT_CPU_LONG = 2;

    private static final long CLK_TCK = 100L;

    // Transient helper commands whose repetition (PPid 1, no package) reads as a leak.
    private static final Set<String> TRANSIENT = new HashSet<>(Arrays.asList(
            "logcat", "sh", "toybox", "sleep", "tail", "inotifywait", "sed", "awk", "cat"));

    /** A displayed row — a single process, a shared-process (one pid, many packages), or a leak group. */
    public static final class Row {
        public final ProcessItem item;                  // representative
        public final ProcessClassifier.Result cls;
        public final List<Integer> pids;                // every pid this row kills
        public final int memberCount;                   // packages (shared) or pids (leak)
        public final boolean isLeak;
        public final String title;
        public final String subtitle;
        public final String meta;
        public final String ram;
        public final String cpu;
        // Fork (白い熊, 2026-12-13): the narrow-column form — the ranking figure alone.
        public String cpuShort;
        public final double cpuPercent;                 // 30-second average, for sorting
        public final long memBytes;                     // for sorting
        // Fork (白い熊, 2026-12-13): every CPU figure of the row (summed over its processes).
        public final CpuFig cpuFig;
        // Fork (白い熊, 2026-12-13): this screen's own cost — our app, its privileged server and the
        // shells it runs. Sunk to the bottom of both CPU rankings: in a refresh the monitor's own
        // dumpsys calls put it at the top and pushed the real culprits down.
        public boolean isSelf;
        // Fork (白い熊, 2026-12-13): why this row matters to the screen's work — "Live wallpaper",
        // "11 overlay windows" — shown in place of the process line. Null otherwise.
        @Nullable
        public String note;
        // Fork (白い熊, +062): set after construction when this row's process matches a leak suspect
        // (the slow objects sampler). A suspect is pinned to the top, shown with its leak note, and
        // is killable + restartable even when the reaper would otherwise protect it.
        public boolean isLeakSuspect;
        // Fork (白い熊 / 地図, 2026-11-12): true only when the suspect is a GENUINE leak (retained
        // screens or growing GPU), false for a merely heavy-but-steady GPU footprint. A heavy row
        // keeps its ordinary colour and position and a calm "high GPU" badge; only a genuine leak is
        // pinned to the top, coloured orange, called LEAKING and offered the kill-and-relaunch pill.
        public boolean leakGenuine;
        public String leakNote;
        public String leakPackage;   // package to force-stop + relaunch, or null (genuine leaks only)

        Row(ProcessItem item, ProcessClassifier.Result cls, List<Integer> pids, int memberCount,
            boolean isLeak, String title, String subtitle, String meta, String ram, String cpu,
            CpuFig cpuFig, long memBytes) {
            this.item = item;
            this.cls = cls;
            this.pids = pids;
            this.memberCount = memberCount;
            this.isLeak = isLeak;
            this.title = title;
            this.subtitle = subtitle;
            this.meta = meta;
            this.ram = ram;
            this.cpu = cpu;
            this.cpuFig = cpuFig;
            this.cpuPercent = cpuFig.avg;
            this.memBytes = memBytes;
            this.isSelf = "self".equals(cls.reason) || "privilege".equals(cls.reason);
        }
    }

    /**
     * Fork (白い熊, 2026-12-13): a row's CPU figures, per cent of one core. {@code now} is the last
     * refresh (~2 s), {@code avg} the last {@link CpuLoad#WINDOW_MS}, {@code life} the process's CPU
     * time over its age; {@code ticks} the CPU time itself (1/100 s). NaN where not yet known.
     */
    public static final class CpuFig {
        public double now = Double.NaN;
        public double avg = Double.NaN;
        public double life = Double.NaN;
        public long ticks;

        void add(@NonNull CpuFig o) {
            now = plus(now, o.now);
            avg = plus(avg, o.avg);
            life = plus(life, o.life);
            ticks += o.ticks;
        }

        private static double plus(double a, double b) {
            if (Double.isNaN(a)) return b;
            if (Double.isNaN(b)) return a;
            return a + b;
        }
    }

    /** Intermediate per-(pid, package) entry before dedup/leak grouping. */
    private static final class Base {
        final ProcessItem item;
        final ProcessClassifier.Result cls;
        final CpuFig fig;

        Base(ProcessItem item, ProcessClassifier.Result cls, CpuFig fig) {
            this.item = item;
            this.cls = cls;
            this.fig = fig;
        }
    }

    private final MutableLiveData<List<Row>> mRows = new MutableLiveData<>();
    // Full (unfiltered) rows from the last load + the live search query. The list
    // posted to the UI is mAllRows filtered by mQuery; the query survives the 2 s
    // auto-refresh because every load re-applies it.
    private volatile List<Row> mAllRows = Collections.emptyList();
    private volatile String mQuery = "";
    // Category filter (faceted, AND across the two dimensions, OR within; 0 = unconstrained).
    // Killability facets OR-combine: a Togglable row (protected now but user-flippable
    // to killable) also matches Protected, so Killable+Togglable = all eventually-killable.
    public static final int F_KILLABLE = 1, F_PROTECTED = 2, F_TOGGLABLE = 4;    // killability dim
    public static final int F_USER = 1, F_SYSTEM = 2, F_SHELL = 4, F_LEAK = 8;  // type dim
    private volatile int mFilterKill = 0;
    private volatile int mFilterType = 0;
    private final MutableLiveData<Boolean> mLoading = new MutableLiveData<>();
    private final MutableLiveData<Pair<Row, Boolean>> mKillResult = new MutableLiveData<>();
    private final MutableLiveData<Pair<Row, Boolean>> mRestartResult = new MutableLiveData<>();
    private final MutableLiveData<int[]> mBulkKillResult = new MutableLiveData<>();  // {ok, total}

    private final java.util.concurrent.atomic.AtomicBoolean mBusy = new java.util.concurrent.atomic.AtomicBoolean(false);
    // Concurrent: the health sampler reads it from its own thread.
    private final Map<String, String> mLabelCache = new java.util.concurrent.ConcurrentHashMap<>();
    private Map<Integer, Long> mPrevTicks;
    private long mPrevSampleMs;
    // pid → ppid, harvested for free from the same /proc/*/stat batch the CPU
    // sampler reads. Used to protect our own shell subtree (see ProcessClassifier
    // .ancestryProtectedPids). Touched only on the serialized background thread.
    private volatile Map<Integer, Integer> mPpid = Collections.emptyMap();
    // pid → process start time (clock ticks since boot, /proc stat field 22),
    // from the same batch. Used for the optional leak min-age filter.
    private volatile Map<Integer, Long> mStart = Collections.emptyMap();
    // Foreground/top app + foreground-service packages, refreshed at most every
    // ACTIVE_TTL_MS (the dumpsys parse is comparatively heavy vs. the /proc tick
    // read, and foreground state changes slowly). Touched only on the serialized
    // background load thread.
    private Set<String> mActivePkgs = Collections.emptySet();
    private long mActivePkgsMs;
    // Fork (白い熊, 2026-12-13): 15 s, was 5 s — the two dumpsys calls are what made system_server
    // spike to 78 % in the monitor's own ranking.
    private static final long ACTIVE_TTL_MS = 15_000L;
    // Fork (白い熊, 2026-12-13): see load() — the process list and our root pids are re-read this often.
    private static final long ENUM_TTL_MS = 10_000L;
    private volatile long mEnumMs;
    private List<ProcessItem> mEnumCache = Collections.emptyList();
    private Set<Integer> mRootCache = Collections.emptySet();
    // Per-pid PSS (proportional set size) — the *accurate* footprint, since RSS
    // double-counts shared pages. Killing a process frees roughly its PSS, so
    // it's the right number for a reaper to rank by. Non-root shell can't read
    // /proc/<pid>/smaps_rollup (ptrace-gated, EPERM cross-process), so the only
    // source is `dumpsys meminfo`, which is heavy — cached for PSS_TTL_MS, much
    // longer than the CPU tick because memory moves slowly. Touched only on the
    // serialized background load thread; rows fall back to RSS when PSS is absent.
    private Map<Integer, Long> mPss = Collections.emptyMap();
    private long mPssMs;
    // Fork (白い熊, 2026-12-13): 30 s, was 15 s — same reason as ACTIVE_TTL_MS; memory moves slowly.
    private static final long PSS_TTL_MS = 30_000L;
    // Fork (白い熊, 2026-12-13): the 30-second window and the whole-phone figures (load thread only).
    private final CpuLoad mCpuLoad = new CpuLoad();
    // Fork: opens sorted by CPU — what a reaper is opened for is "what is burning
    // the CPU right now", and RAM is the standing state you can look up any time.
    // The very first load has no previous tick sample, so every cpuPercent is NaN
    // and sort() falls through to the RAM comparator; the CPU order lands on the
    // next refresh (one interval later). Session-only, like the toolbar toggle.
    private volatile int mSort = SORT_CPU;

    // Fork: system-health header (see SystemHealth). The fast half is sampled on
    // the serialized load thread; the slow half (dumpsys meminfo --checkin, ~9 s)
    // on a thread of its own, at most every OBJECTS_TTL_MS, so it never holds up
    // a refresh. Baselines are per session: "growth since you opened this".
    private final MutableLiveData<SystemHealth> mHealth = new MutableLiveData<>();
    @Nullable
    private volatile SystemHealth mLastHealth;
    private volatile List<SystemHealth.Suspect> mSuspects = SystemHealth.emptySuspects();
    private volatile boolean mObjectsSampled;
    private final java.util.concurrent.atomic.AtomicBoolean mObjectsBusy = new java.util.concurrent.atomic.AtomicBoolean(false);
    private volatile long mObjectsMs;
    private static final long OBJECTS_TTL_MS = 60_000L;
    private final Map<Integer, Long> mGfxBaseline = new HashMap<>();  // objects thread only
    private long[] mPrevVm;
    private long mPrevVmMs;
    private volatile long mAllocatorPss = -1;
    private long mAllocatorBaseline = -1;

    // Fork (白い熊, 2026-11-15): the "new processes cannot start" watch — see ForkStartWatch.
    private final ForkStartWatch mForkWatch = ForkStartWatch.get();
    private final MutableLiveData<ForkStartWatch.Snapshot> mForkStart = new MutableLiveData<>();
    private final MutableLiveData<ForkStartWatch.Probe> mProbeResult = new MutableLiveData<>();
    private final MutableLiveData<FixResult> mFixResult = new MutableLiveData<>();
    // usap64/usap32 pool processes counted in the last /proc stat batch (load thread only).
    private int mUsapCount;

    public ProcessMonitorViewModel(@NonNull Application application) {
        super(application);
    }

    public MutableLiveData<List<Row>> getRows() {
        return mRows;
    }

    /** Fork: why the process list could not be read, or null. Set before the rows are posted. */
    @Nullable
    private volatile String mListError;

    @Nullable
    public String getListError() {
        return mListError;
    }

    public MutableLiveData<SystemHealth> getHealth() {
        return mHealth;
    }

    public MutableLiveData<ForkStartWatch.Snapshot> getForkStart() {
        return mForkStart;
    }

    public MutableLiveData<ForkStartWatch.Probe> getProbeResult() {
        return mProbeResult;
    }

    public MutableLiveData<FixResult> getFixResult() {
        return mFixResult;
    }

    /** The loaded row that kills {@code pid}, if any (the health header's suspects link to it). */
    @Nullable
    public Row findRowByPid(int pid) {
        for (Row r : mAllRows) {
            if (r.pids.contains(pid)) return r;
        }
        return null;
    }

    /** Live search filter (matches the app label / process name / package). */
    public void setQuery(@Nullable String query) {
        mQuery = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        mRows.postValue(filterRows(mAllRows));
    }

    /** Category filter: killMask over {@code F_KILLABLE/F_PROTECTED}, typeMask over {@code F_USER/SYSTEM/SHELL/LEAK}. */
    public void setFilter(int killMask, int typeMask) {
        mFilterKill = killMask;
        mFilterType = typeMask;
        mRows.postValue(filterRows(mAllRows));
    }

    public int getFilterKill() {
        return mFilterKill;
    }

    public int getFilterType() {
        return mFilterType;
    }

    @NonNull
    private List<Row> filterRows(@NonNull List<Row> rows) {
        String q = mQuery;
        boolean hasQuery = !q.isEmpty();
        boolean hasFilter = mFilterKill != 0 || mFilterType != 0;
        if (!hasQuery && !hasFilter) return rows;
        List<Row> out = new ArrayList<>(rows.size());
        for (Row r : rows) {
            if (hasQuery) {
                String pkg = (r.item instanceof AppProcessItem)
                        ? ((AppProcessItem) r.item).packageInfo.packageName : null;
                boolean m = (r.title != null && r.title.toLowerCase(Locale.ROOT).contains(q))
                        || (r.subtitle != null && r.subtitle.toLowerCase(Locale.ROOT).contains(q))
                        || (pkg != null && pkg.toLowerCase(Locale.ROOT).contains(q));
                if (!m) continue;
            }
            if (mFilterKill != 0 && (mFilterKill & killBits(r)) == 0) continue;
            if (mFilterType != 0 && (mFilterType & typeOf(r)) == 0) continue;
            out.add(r);
        }
        return out;
    }

    /** The row's killability facets — {@code F_KILLABLE}, or {@code F_PROTECTED} (+ {@code F_TOGGLABLE} when flippable). */
    private static int killBits(@NonNull Row r) {
        if (r.cls.killable) return F_KILLABLE;
        int bits = F_PROTECTED;
        if (isTogglable(r)) bits |= F_TOGGLABLE;
        return bits;
    }

    /** Protected now, but the user can flip it to killable: a "you" mark or an overridable denylist app. */
    private static boolean isTogglable(@NonNull Row r) {
        if (r.cls.killable) return false;
        if ("you".equals(r.cls.reason)) return true;
        String pkg = (r.item instanceof AppProcessItem)
                ? ((AppProcessItem) r.item).packageInfo.packageName : null;
        return ProcessClassifier.isOverridableDenylist(pkg);
    }

    /** Fork (白い熊, 2026-12-15): every row before search and filters — the share bar's counts. */
    @NonNull
    public List<Row> getAllRows() {
        return mAllRows;
    }

    /** Fork (白い熊, 2026-12-15): the type facet, for the share bar — every row is exactly one. */
    public static int typeOfRow(@NonNull Row r) {
        return typeOf(r);
    }

    /** The row's type facet — one of {@code F_USER/F_SYSTEM/F_SHELL/F_LEAK}. */
    private static int typeOf(@NonNull Row r) {
        if (r.isLeak) return F_LEAK;
        if (r.cls.method == ProcessClassifier.METHOD_SIGKILL) return F_SHELL;  // shell-owned (uid 2000)
        if (r.item.uid < Process.FIRST_APPLICATION_UID) return F_SYSTEM;       // system/native
        ApplicationInfo ai = (r.item instanceof AppProcessItem)
                ? ((AppProcessItem) r.item).packageInfo.applicationInfo : null;
        if (ai != null && (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) return F_SYSTEM;  // system app
        return F_USER;
    }

    public MutableLiveData<Boolean> getLoading() {
        return mLoading;
    }

    public MutableLiveData<Pair<Row, Boolean>> getKillResult() {
        return mKillResult;
    }

    public MutableLiveData<Pair<Row, Boolean>> getRestartResult() {
        return mRestartResult;
    }

    public MutableLiveData<int[]> getBulkKillResult() {
        return mBulkKillResult;
    }

    public int getSort() {
        return mSort;
    }

    public void setSort(int sort) {
        mSort = sort;
    }

    /** Fork (白い熊, 2026-12-13): the refresh button — enumerate anew instead of using the 10 s cache. */
    public void loadFresh() {
        mEnumMs = 0;
        load();
    }

    public void load() {
        if (!mBusy.compareAndSet(false, true)) {
            return;
        }
        mLoading.postValue(true);
        ThreadUtils.postOnBackgroundThread(() -> {
            try {
                Context ctx = getApplication();
                PackageManager pm = ctx.getPackageManager();
                String selfPkg = BuildConfig.APPLICATION_ID;
                String ime = activeImePackage();
                boolean root = Ops.isWorkingUidRoot();
                Set<String> userProtected = ReaperPrefs.getProtectedPackages(ctx);
                Set<String> allowedOverride = ReaperPrefs.getAllowedPackages(ctx);
                Set<String> active = activePackages();
                pssMemory();  // refresh mPss (cached); row builders read it below

                // Enumerate FIRST, then read /proc/*/stat — the stat snapshot both
                // supplies CPU ticks + PPid and acts as a liveness filter. Our own
                // command pipeline (ProcessParser's `ps`, our `cat`/`sed`/`sh`)
                // spawns transient helpers that land in the enumeration but die
                // milliseconds later; they share the names in TRANSIENT (sh/cat/…)
                // so they'd masquerade as leaks. Dropping any pid absent from the
                // (later) stat read removes those ghosts; the persistent server
                // shell that survives is caught by ancestry below.
                // Fork (白い熊, 2026-12-13): the full enumeration (every /proc entry read and parcelled
                // by the server) and the root grep (every /proc/*/cmdline) run every ENUM_TTL_MS, not
                // every refresh — they were most of the monitor's own 0.7 core. Between them the cached
                // list is kept alive by the cheap stat read below; a new process shows within 10 s.
                long enumNow = SystemClock.elapsedRealtime();
                if (mEnumMs == 0 || enumNow - mEnumMs >= ENUM_TTL_MS || mEnumCache.isEmpty()) {
                    mEnumCache = ProcessParser.getRunningProcessList();
                    mRootCache = grepOurRootPids();
                    mEnumMs = enumNow;
                    // Fork (白い熊, 2026-12-27): an enumeration that failed is not "no processes".
                    mListError = mEnumCache.isEmpty() ? ProcessParser.getLastError() : null;
                }
                List<ProcessItem> procsRaw = mEnumCache;
                Map<Integer, Long> ticks = sampleCpuTicks();  // also refreshes mPpid
                long nowMs = SystemClock.elapsedRealtime();
                Map<Integer, Long> prev = mPrevTicks;
                double dtSec = (mPrevSampleMs > 0) ? (nowMs - mPrevSampleMs) / 1000.0 : 0;

                List<ProcessItem> procs;
                if (ticks.isEmpty()) {
                    procs = procsRaw;  // stat read failed — don't filter everything out
                } else {
                    procs = new ArrayList<>(procsRaw.size());
                    for (ProcessItem p : procsRaw) {
                        if (ticks.containsKey(p.pid)) procs.add(p);  // still alive
                    }
                }

                // 1. Classify every per-(pid, package) entry. Our own shell subtree
                //    (the privileged server + the shells it runs commands through)
                //    is protected by ancestry so the reaper can't sever its own kill.
                Set<Integer> seedRoots = mRootCache;
                Set<Integer> ancestryProtected =
                        ProcessClassifier.ancestryProtectedPids(procs, mPpid, seedRoots, selfPkg);
                List<Base> base = new ArrayList<>();
                for (ProcessItem p : procs) {
                    ProcessClassifier.Result cls = ProcessClassifier.classify(
                            p, selfPkg, ime, root, userProtected, active, ancestryProtected, allowedOverride);
                    base.add(new Base(p, cls, cpuFigFor(p, prev, ticks, dtSec)));
                }
                mPrevTicks = ticks;
                mPrevSampleMs = nowMs;

                // 2. Dedup by pid — a shared process (e.g. system_server) appears
                //    once per package; collapse it into a single row.
                LinkedHashMap<Integer, List<Base>> byPid = new LinkedHashMap<>();
                for (Base b : base) {
                    List<Base> list = byPid.get(b.item.pid);
                    if (list == null) {
                        list = new ArrayList<>();
                        byPid.put(b.item.pid, list);
                    }
                    list.add(b);
                }
                List<Row> rows = new ArrayList<>();
                List<Base> leakCandidates = new ArrayList<>();
                // App processes grouped by package: a multi-process app (browser main
                // + :tab/:gpu children, etc.) collapses into ONE row — force-stop kills
                // the whole package anyway, so N near-identical rows are just noise.
                LinkedHashMap<String, List<Base>> byPkg = new LinkedHashMap<>();
                for (List<Base> grp : byPid.values()) {
                    Base rep = grp.get(0);
                    if (grp.size() > 1) {
                        rows.add(sharedRow(ctx, pm, grp));
                    } else if (rep.cls.killable && rep.cls.method == ProcessClassifier.METHOD_SIGKILL) {
                        // Shell-owned (uid 2000) process — defer; it may be a leak
                        // member. NOTE: ProcessParser tags these as AppProcessItem
                        // (uid 2000 == com.android.shell), so gate on the SIGKILL
                        // method (= shell-owned), NOT on the item type.
                        leakCandidates.add(rep);
                    } else if (isAppGroupable(rep)) {
                        String pkg = ((AppProcessItem) rep.item).packageInfo.packageName;
                        List<Base> list = byPkg.get(pkg);
                        if (list == null) {
                            list = new ArrayList<>();
                            byPkg.put(pkg, list);
                        }
                        list.add(rep);
                    } else {
                        rows.add(singleRow(ctx, pm, rep));
                    }
                }
                for (List<Base> g : byPkg.values()) {
                    rows.add(g.size() == 1 ? singleRow(ctx, pm, g.get(0)) : appRow(ctx, pm, g));
                }

                // 3. Leak grouping — cluster identical package-less shell commands.
                LinkedHashMap<String, List<Base>> byComm = new LinkedHashMap<>();
                for (Base b : leakCandidates) {
                    String comm = comm(b.item);
                    List<Base> list = byComm.get(comm);
                    if (list == null) {
                        list = new ArrayList<>();
                        byComm.put(comm, list);
                    }
                    list.add(b);
                }
                int leakCount = MonitorPrefs.getLeakThreshold(ctx);
                int transientFloor = Math.min(2, leakCount);
                int leakMinAge = MonitorPrefs.getLeakMinAgeSec(ctx);
                for (Map.Entry<String, List<Base>> e : byComm.entrySet()) {
                    List<Base> g = e.getValue();
                    boolean countOk = g.size() >= leakCount
                            || (TRANSIENT.contains(e.getKey()) && g.size() >= transientFloor);
                    // Optional: require the cluster to be sustained — its OLDEST
                    // member must have lived at least leakMinAge seconds — so a
                    // momentary burst of identical processes isn't flagged.
                    boolean ageOk = leakMinAge <= 0;
                    if (!ageOk) {
                        for (Base b : g) {
                            if (ageSec(b.item.pid) >= leakMinAge) {
                                ageOk = true;
                                break;
                            }
                        }
                    }
                    boolean leak = countOk && ageOk;
                    if (leak) {
                        rows.add(leakRow(ctx, e.getKey(), g));
                    } else {
                        for (Base b : g) rows.add(singleRow(ctx, pm, b));
                    }
                }

                markLeakSuspects(rows);
                for (Row r : rows) r.cpuShort = cpuTextShort(ctx, r.cpuFig);
                SystemHealth.Load load = buildLoad(ctx, rows);
                sort(rows);
                mAllRows = rows;
                mRows.postValue(filterRows(rows));
                publishHealth(ctx, load);
                // Only a successful stat batch says anything about the pool.
                if (!ticks.isEmpty()) mForkStart.postValue(mForkWatch.tick(ctx, mUsapCount));
                maybeSampleObjects(ctx);
            } finally {
                mLoading.postValue(false);
                mBusy.set(false);
            }
        });
    }

    @NonNull
    private Row singleRow(@NonNull Context ctx, @NonNull PackageManager pm, @NonNull Base b) {
        ProcessItem p = b.item;
        String title, subtitle;
        // Shell-owned processes (SIGKILL) are tagged com.android.shell by
        // ProcessParser — show their actual command, not the "Shell" label.
        if (p instanceof AppProcessItem && b.cls.method != ProcessClassifier.METHOD_SIGKILL) {
            PackageInfo pi = ((AppProcessItem) p).packageInfo;
            title = labelFor(pi, pm);
            subtitle = !TextUtils.isEmpty(p.name) ? p.name : pi.packageName;
        } else {
            title = comm(p);
            subtitle = p.getCommandlineArgsAsString();
        }
        long mem = memBytesFor(p);
        return new Row(p, b.cls, Collections.singletonList(p.pid), 1, false,
                title, subtitle, meta(p), Formatter.formatShortFileSize(ctx, mem),
                cpuText(ctx, b.fig), b.fig, mem);
    }

    @NonNull
    private Row sharedRow(@NonNull Context ctx, @NonNull PackageManager pm, @NonNull List<Base> grp) {
        Base rep = grp.get(0);
        ProcessItem p = rep.item;
        // Fork (+156): system_server rewrites its argv and pads it with blanks; untrimmed, the title
        // wrapped the verdict ("Busy: system_server ⟷ at 52%") and ellipsised the list row.
        String proc = p.getCommandlineArgsAsString();
        if (proc != null) proc = proc.replaceAll("\\s+", " ").trim();
        if (TextUtils.isEmpty(proc)) proc = comm(p);
        StringBuilder apps = new StringBuilder();
        for (int i = 0; i < grp.size() && i < 4; i++) {
            if (i > 0) apps.append(", ");
            ProcessItem mi = grp.get(i).item;
            apps.append(mi instanceof AppProcessItem
                    ? labelFor(((AppProcessItem) mi).packageInfo, pm) : comm(mi));
        }
        if (grp.size() > 4) apps.append(", …");
        String subtitle = grp.size() + " apps: " + apps;
        long mem = memBytesFor(p);
        return new Row(p, rep.cls, Collections.singletonList(p.pid), grp.size(), false,
                proc, subtitle, meta(p), Formatter.formatShortFileSize(ctx, mem),
                cpuText(ctx, rep.fig), rep.fig, mem);
    }

    /** A real app process (uid ≥ 10000, has a package, not a shell pid) — groupable by package. */
    private static boolean isAppGroupable(@NonNull Base b) {
        return b.item instanceof AppProcessItem
                && b.item.uid >= Process.FIRST_APPLICATION_UID
                && b.cls.method != ProcessClassifier.METHOD_SIGKILL;
    }

    /** One row for all of an app's processes (main + children); sums RAM/CPU, kills via force-stop. */
    @NonNull
    private Row appRow(@NonNull Context ctx, @NonNull PackageManager pm, @NonNull List<Base> group) {
        long mem = 0;
        CpuFig cpu = new CpuFig();
        List<Integer> pids = new ArrayList<>(group.size());
        Base rep = group.get(0);
        for (Base b : group) {
            long m = memBytesFor(b.item);
            mem += m;
            cpu.add(b.fig);
            pids.add(b.item.pid);
            if (m > memBytesFor(rep.item)) rep = b;  // representative = heaviest (usually the main)
        }
        PackageInfo pi = ((AppProcessItem) rep.item).packageInfo;
        String title = labelFor(pi, pm);
        String subtitle = ctx.getString(io.github.muntashirakon.AppManager.R.string.monitor_n_processes, group.size());
        return new Row(rep.item, rep.cls, pids, group.size(), false,
                title, subtitle, meta(rep.item), Formatter.formatShortFileSize(ctx, mem),
                cpuText(ctx, cpu), cpu, mem);
    }

    @NonNull
    private Row leakRow(@NonNull Context ctx, @NonNull String comm, @NonNull List<Base> g) {
        long mem = 0;
        CpuFig cpu = new CpuFig();
        List<Integer> pids = new ArrayList<>(g.size());
        for (Base b : g) {
            mem += memBytesFor(b.item);
            cpu.add(b.fig);
            pids.add(b.item.pid);
        }
        ProcessItem rep = g.get(0).item;
        String title = comm + "  ×" + g.size();
        String subtitle = ctx.getString(io.github.muntashirakon.AppManager.R.string.monitor_leak_subtitle, g.size());
        String meta = "uid " + rep.uid + "  ·  SIGKILL";
        return new Row(rep, g.get(0).cls, pids, g.size(), true,
                title, subtitle, meta, Formatter.formatShortFileSize(ctx, mem),
                cpuText(ctx, cpu), cpu, mem);
    }

    // Fork (白い熊, +062): mark the rows whose process is a current leak suspect, so they render as
    // ordinary cards (not header text), pin to the top, and offer kill + restart. Matching by pid to
    // an existing row means a killed suspect's row is simply gone on the next refresh — which is why
    // killing one removes it from the "leaking" set, where the old header text (cached 60 s) did not.
    private void markLeakSuspects(@NonNull List<Row> rows) {
        List<SystemHealth.Suspect> suspects = mSuspects;
        if (suspects.isEmpty()) return;
        Map<Integer, SystemHealth.Suspect> byPid = new HashMap<>(suspects.size());
        for (SystemHealth.Suspect s : suspects) byPid.put(s.pid, s);
        Context ctx = getApplication();
        for (Row r : rows) {
            SystemHealth.Suspect s = null;
            for (Integer pid : r.pids) {
                s = byPid.get(pid);
                if (s != null) break;
            }
            if (s == null) continue;
            r.isLeakSuspect = true;
            r.leakGenuine = s.isLeak();
            r.leakNote = leakNoteFor(ctx, s);
            // Only a genuine leak gets a kill-and-relaunch target — a heavy-but-fine map must not be
            // force-stopped just for holding GPU memory.
            r.leakPackage = s.isLeak() && (r.item instanceof AppProcessItem)
                    ? ((AppProcessItem) r.item).packageInfo.packageName : null;
        }
    }

    @NonNull
    private String leakNoteFor(@NonNull Context ctx, @NonNull SystemHealth.Suspect s) {
        StringBuilder sb = new StringBuilder();
        if (s.leaksActivities()) {
            sb.append(s.activities).append(" activities · ").append(s.windows)
                    .append(s.windows == 1 ? " window · " : " windows · ")
                    .append(Formatter.formatShortFileSize(ctx, s.graphicsBytes)).append(" GPU · leaking screens");
        } else if (s.graphicsGrowthBytes >= SystemHealth.GRAPHICS_GROWTH_BYTES) {
            sb.append(Formatter.formatShortFileSize(ctx, s.graphicsBytes)).append(" GPU · +")
                    .append(Formatter.formatShortFileSize(ctx, s.graphicsGrowthBytes)).append(" since opened");
        } else {
            sb.append(Formatter.formatShortFileSize(ctx, s.graphicsBytes)).append(" GPU memory");
        }
        return sb.toString();
    }

    private void sort(@NonNull List<Row> rows) {
        final int sort = mSort;
        final boolean byCpu = sort == SORT_CPU || sort == SORT_CPU_LONG;
        Collections.sort(rows, (a, b) -> {
            // Genuine leaks and leak clusters pinned to the top — the most actionable rows. A merely
            // heavy GPU app is NOT pinned (it already sorts high by its memory) — only marked.
            boolean ap = a.isLeak || a.leakGenuine;
            boolean bp = b.isLeak || b.leakGenuine;
            if (ap != bp) return ap ? -1 : 1;
            if (byCpu) {
                // Fork (白い熊, 2026-12-13): this screen's own processes sink — their cost is the
                // measuring, not the phone's load (shown separately in the CPU pill).
                if (a.isSelf != b.isSelf) return a.isSelf ? 1 : -1;
                double va = sort == SORT_CPU_LONG ? a.cpuFig.life : a.cpuPercent;
                double vb = sort == SORT_CPU_LONG ? b.cpuFig.life : b.cpuPercent;
                // Until the window has two samples, fall back to the last refresh.
                if (Double.isNaN(va)) va = a.cpuFig.now;
                if (Double.isNaN(vb)) vb = b.cpuFig.now;
                double ca = Double.isNaN(va) ? -1 : va;
                double cb = Double.isNaN(vb) ? -1 : vb;
                int c = Double.compare(cb, ca);
                if (c != 0) return c;
            }
            return Long.compare(b.memBytes, a.memBytes);
        });
    }

    public void kill(@NonNull Row row) {
        ThreadUtils.postOnBackgroundThread(() -> {
            boolean ok = doKill(row);
            mObjectsMs = 0;  // a kill changes who leaks — re-sample the suspects at once
            mEnumMs = 0;  // a kill changes the process list — enumerate anew
            mKillResult.postValue(new Pair<>(row, ok));
        });
    }

    /**
     * Fork (白い熊, +062): force-stop a LEAKING app and relaunch it, even one the reaper protects —
     * the protection stops accidental kills, but a leak is a reason to kill, and apps that must keep
     * running (e.g. the automation driver) are restarted so they shed the leak and carry on. Always
     * a force-stop of the package (the system allows it regardless of the reaper's own policy).
     */
    public void killAndRestartLeak(@NonNull Row row) {
        ThreadUtils.postOnBackgroundThread(() -> {
            boolean ok = false;
            String pkg = row.leakPackage;
            if (pkg != null) {
                try {
                    PackageManagerCompat.forceStopPackage(pkg, UserHandleHidden.getUserId(row.item.uid));
                    ok = true;
                } catch (Throwable ignore) {
                }
                if (ok) relaunch(pkg);
            }
            mObjectsMs = 0;  // force the suspect set to be recomputed on the next sample
            mEnumMs = 0;  // a kill changes the process list — enumerate anew
            mRestartResult.postValue(new Pair<>(row, ok));
        });
    }

    private void relaunch(@NonNull String pkg) {
        try {
            Context ctx = getApplication();
            android.content.Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(launch);
            }
        } catch (Throwable ignore) {
            // No launcher entry, or launch refused — the force-stop still shed the leak.
        }
    }

    public void killSelected(@NonNull List<Row> rows) {
        ThreadUtils.postOnBackgroundThread(() -> {
            int ok = 0, total = 0;
            for (Row row : rows) {
                if (!row.cls.killable) continue;
                total++;
                if (doKill(row)) ok++;
            }
            mBulkKillResult.postValue(new int[]{ok, total});
        });
    }

    private boolean doKill(@NonNull Row row) {
        try {
            if (row.cls.method == ProcessClassifier.METHOD_FORCE_STOP
                    && row.item instanceof AppProcessItem) {
                String pkg = ((AppProcessItem) row.item).packageInfo.packageName;
                PackageManagerCompat.forceStopPackage(pkg, UserHandleHidden.getUserId(row.item.uid));
                return true;
            } else if (row.cls.method == ProcessClassifier.METHOD_SIGKILL) {
                StringBuilder pids = new StringBuilder();
                for (Integer pid : row.pids) pids.append(pid).append(' ');
                String pl = pids.toString().trim();
                if (pl.isEmpty()) return false;
                // Report by whether the kill was PERMITTED, not by an immediate
                // liveness probe. `kill -9` returns before the kernel finishes
                // teardown, so checking /proc right after races a dying/zombie
                // entry and reports a false failure (the row vanishes yet the toast
                // says "Couldn't kill"). For a same-uid SIGKILL the only true
                // failure is EPERM ("Operation not permitted"); ESRCH ("No such
                // process" — a member already exited) means the goal is met.
                Runner.Result r = Runner.runCommand("kill -9 " + pl + " 2>&1");
                if (r == null) return false;
                for (String l : r.getOutputAsList()) {
                    String low = l.toLowerCase(Locale.ROOT);
                    if (low.contains("not permitted") || low.contains("permission denied")) {
                        return false;
                    }
                }
                return true;
            }
        } catch (Throwable t) {
            // fall through to false
        }
        return false;
    }

    // ---- Fork (白い熊, 2026-11-15): process-start probe and staged fix -------------

    /** A background app the fix may stop. */
    public static final class FixCandidate {
        @NonNull
        public final String pkg;
        public final int userId;
        @NonNull
        public final String label;
        public final long memBytes;
        public final double cpuPercent;
        /** Age of the app's process in seconds, 0 when unknown. */
        public final long ageSec;

        FixCandidate(@NonNull String pkg, int userId, @NonNull String label, long memBytes, double cpuPercent,
                     long ageSec) {
            this.ageSec = ageSec;
            this.pkg = pkg;
            this.userId = userId;
            this.label = label;
            this.memBytes = memBytes;
            this.cpuPercent = cpuPercent;
        }
    }

    public static final int FIX_STAGE_PROBE = 0;
    public static final int FIX_STAGE_KILL = 1;
    public static final int FIX_STAGE_FORCE_STOP = 2;

    public static final class FixResult {
        public final int stage;
        public final int stopped;
        public final long memFreeBefore, memFreeAfter, memAvailBefore, memAvailAfter;
        @NonNull
        public final ForkStartWatch.Probe probe;

        FixResult(int stage, int stopped, long memFreeBefore, long memFreeAfter, long memAvailBefore,
                  long memAvailAfter, @NonNull ForkStartWatch.Probe probe) {
            this.stage = stage;
            this.stopped = stopped;
            this.memFreeBefore = memFreeBefore;
            this.memFreeAfter = memFreeAfter;
            this.memAvailBefore = memAvailBefore;
            this.memAvailAfter = memAvailAfter;
            this.probe = probe;
        }
    }

    /**
     * The apps a fix may stop, heaviest first: exactly the rows the reaper already
     * calls killable by force-stop. That leaves out everything in use (on screen,
     * playing, in a call — a foreground service), the user's protected set, the
     * built-in denylist (launcher, Tasker, keyboard…) and the privilege chain;
     * 雫 and 自由作業盤 are excluded by name as well, whatever the classifier says.
     */
    @NonNull
    public List<FixCandidate> fixCandidates() {
        List<FixCandidate> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Row r : mAllRows) {
            if (!r.cls.killable || r.cls.method != ProcessClassifier.METHOD_FORCE_STOP) continue;
            if (!(r.item instanceof AppProcessItem) || r.item.uid < Process.FIRST_APPLICATION_UID) continue;
            String pkg = ((AppProcessItem) r.item).packageInfo.packageName;
            if (pkg == null || neverStop(pkg) || !seen.add(pkg)) continue;
            out.add(new FixCandidate(pkg, UserHandleHidden.getUserId(r.item.uid), r.title != null ? r.title : pkg,
                    r.memBytes, Double.isNaN(r.cpuPercent) ? 0 : r.cpuPercent, (long) ageSec(r.item.pid)));
        }
        Collections.sort(out, (a, b) -> Long.compare(b.memBytes, a.memBytes));
        return out;
    }

    private static boolean neverStop(@NonNull String pkg) {
        return ForkFix.neverStop(pkg);
    }

    // ---- Fork (白い熊, +097): kernel-memory comparison — see KernelMemWatch ----------

    /** Empty = the first snapshot was just taken; otherwise the comparison text. */
    private final MutableLiveData<String> mCompareResult = new MutableLiveData<>();

    public MutableLiveData<String> getCompareResult() {
        return mCompareResult;
    }

    /** Wall time of the comparison's first snapshot, or 0. */
    public long compareBaseMs() {
        return KernelMemWatch.get().compareBaseMs();
    }

    public void compareStart() {
        ThreadUtils.postOnBackgroundThread(() -> {
            KernelMemWatch.get().compareStart();
            mCompareResult.postValue("");
        });
    }

    public void compareNow() {
        ThreadUtils.postOnBackgroundThread(() -> {
            String text = KernelMemWatch.get().compare(getApplication());
            mCompareResult.postValue(text == null ? "" : text);
        });
    }

    public void compareClear() {
        KernelMemWatch.get().compareClear();
    }

    /** The kernel-memory growth report: what the growth follows. */
    private final MutableLiveData<String> mReportResult = new MutableLiveData<>();

    public MutableLiveData<String> getReportResult() {
        return mReportResult;
    }

    // Fork (+105): the filter-program room — FilterPool.
    private final MutableLiveData<FilterPool.Summary> mPoolResult = new MutableLiveData<>();

    public MutableLiveData<FilterPool.Summary> getPoolResult() {
        return mPoolResult;
    }

    /** 0 = just read, 1 = measure now. */
    public void pool(int what) {
        ThreadUtils.postOnBackgroundThread(() -> {
            FilterPool.Summary s;
            try {
                s = FilterPool.run(getApplication(), what);
            } catch (Throwable t) {
                s = new FilterPool.Summary();
                s.headline = String.valueOf(t);
            }
            mPoolResult.postValue(s);
        });
    }

    public void kernelReport() {
        ThreadUtils.postOnBackgroundThread(() ->
                mReportResult.postValue(KernelMemWatch.get().report(getApplication())));
    }

    /** Run the fork probe now; the result arrives on {@link #getProbeResult()}. */
    public void runProbe() {
        ThreadUtils.postOnBackgroundThread(() ->
                mProbeResult.postValue(mForkWatch.probe(getApplication(), "manual")));
    }

    /** Fix step 0: probe only, nothing stopped. The result arrives on {@link #getFixResult()}. */
    public void fixProbe() {
        ThreadUtils.postOnBackgroundThread(() -> {
            long[] mem = ForkStartWatch.readMeminfo();
            ForkStartWatch.Probe p = mForkWatch.probe(getApplication(), "fix-step-0");
            mFixResult.postValue(new FixResult(FIX_STAGE_PROBE, 0, mem[0], mem[0], mem[1], mem[1], p));
        });
    }

    /**
     * Fix step 1 ({@code forceStop} false): ask the system to kill the chosen
     * apps' background processes — which the system itself refuses for anything
     * not in the background. Step 2 ({@code forceStop} true): force-stop them.
     * Either way the apps go in two random halves with a probe after each, and
     * the second half is left alone when the first already cured it — see
     * {@link ForkFix#run}.
     */
    /**
     * Fork (+101): the panel's one-tap fix — exactly what the notification's button does: end the
     * apps the system itself lists as cached, in two halves with a probe after each.
     */
    public void fixFreeMemory() {
        ThreadUtils.postOnBackgroundThread(() -> {
            ForkFix.Outcome o = ForkFix.run(getApplication(), ForkFix.cachedTargets(), false, "panel");
            mObjectsMs = 0;
            mEnumMs = 0;  // a kill changes the process list — enumerate anew
            mFixResult.postValue(new FixResult(FIX_STAGE_KILL, o.stopped,
                    o.before[0], o.after[0], o.before[1], o.after[1], o.probe));
        });
    }

    public void fixStop(@NonNull List<FixCandidate> chosen, boolean forceStop) {
        ThreadUtils.postOnBackgroundThread(() -> {
            List<ForkFix.Target> targets = new ArrayList<>();
            for (FixCandidate c : chosen) {
                targets.add(new ForkFix.Target(c.pkg, c.userId, c.memBytes, c.ageSec, c.cpuPercent));
            }
            ForkFix.Outcome o = ForkFix.run(getApplication(), targets, forceStop, "monitor");
            mObjectsMs = 0;
            mEnumMs = 0;  // a kill changes the process list — enumerate anew
            mFixResult.postValue(new FixResult(forceStop ? FIX_STAGE_FORCE_STOP : FIX_STAGE_KILL, o.stopped,
                    o.before[0], o.after[0], o.before[1], o.after[1], o.probe));
        });
    }

    @NonNull
    private CpuFig cpuFigFor(@NonNull ProcessItem p, @Nullable Map<Integer, Long> prev,
                             @NonNull Map<Integer, Long> ticks, double dtSec) {
        CpuFig f = new CpuFig();
        Long cur = ticks.get(p.pid);
        if (cur == null) return f;
        f.ticks = cur;
        if (prev != null && dtSec > 0.05) {
            Long pv = prev.get(p.pid);
            if (pv != null) f.now = 100.0 * Math.max(0, cur - pv) / CLK_TCK / dtSec;
        }
        f.avg = mCpuLoad.avgPercent(p.pid);
        double age = ageSec(p.pid);
        if (age >= 1) f.life = 100.0 * cur / CLK_TCK / age;
        return f;
    }

    /**
     * Fork (白い熊, 2026-12-13): the row's CPU text. By CPU: the 30-second average and the last
     * refresh ("48.2% CPU · now 50.5%"); by long-term CPU: CPU time and its average over the
     * process's life; by RAM: the 30-second average alone.
     */
    @NonNull
    private String cpuText(@NonNull Context ctx, @NonNull CpuFig f) {
        if (mSort == SORT_CPU_LONG) {
            if (f.ticks <= 0 && Double.isNaN(f.life)) return "—";
            return ctx.getString(io.github.muntashirakon.AppManager.R.string.monitor_cpu_long,
                    duration(ctx, f.ticks / CLK_TCK), pct(f.life));
        }
        double avg = Double.isNaN(f.avg) ? f.now : f.avg;
        if (Double.isNaN(avg)) return "—";
        if (mSort == SORT_CPU && !Double.isNaN(f.now) && !Double.isNaN(f.avg)) {
            return ctx.getString(io.github.muntashirakon.AppManager.R.string.monitor_cpu_avg_now, pct(avg), pct(f.now));
        }
        return ctx.getString(io.github.muntashirakon.AppManager.R.string.monitor_cpu_avg, pct(avg));
    }

    /** The narrow-column form: the figure the list is ranked by, alone. */
    @NonNull
    private String cpuTextShort(@NonNull Context ctx, @NonNull CpuFig f) {
        if (mSort == SORT_CPU_LONG) {
            if (Double.isNaN(f.life)) return "—";
            return ctx.getString(io.github.muntashirakon.AppManager.R.string.monitor_cpu_avg, pct(f.life));
        }
        double avg = Double.isNaN(f.avg) ? f.now : f.avg;
        if (Double.isNaN(avg)) return "—";
        return ctx.getString(io.github.muntashirakon.AppManager.R.string.monitor_cpu_avg, pct(avg));
    }

    @NonNull
    static String pct(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "—";
        return String.format(Locale.US, "%.1f%%", v);
    }

    @NonNull
    static String duration(@NonNull Context ctx, long sec) {
        if (sec >= 3600) {
            return ctx.getString(io.github.muntashirakon.AppManager.R.string.monitor_cpu_dur_h, sec / 3600, (sec % 3600) / 60);
        }
        if (sec >= 60) {
            return ctx.getString(io.github.muntashirakon.AppManager.R.string.monitor_cpu_dur_m, sec / 60, sec % 60);
        }
        return ctx.getString(io.github.muntashirakon.AppManager.R.string.monitor_cpu_dur_s, sec);
    }

    @NonNull
    private static String meta(@NonNull ProcessItem p) {
        String user = !TextUtils.isEmpty(p.user) ? p.user : ("uid " + p.uid);
        return "PID " + p.pid + "  ·  " + user + (!TextUtils.isEmpty(p.state) ? "  ·  " + p.state : "");
    }

    private static final long THERMAL_WINDOW_MS = 30_000L;
    private final java.util.ArrayDeque<long[]> mThermalHistory = new java.util.ArrayDeque<>();

    /** {median thermal status of the last 30 s, readings in it}. Load thread only. */
    @NonNull
    private int[] thermalLasting(int status) {
        long now = SystemClock.elapsedRealtime();
        if (status >= 0) mThermalHistory.addLast(new long[]{now, status});
        while (!mThermalHistory.isEmpty() && now - mThermalHistory.peekFirst()[0] > THERMAL_WINDOW_MS) {
            mThermalHistory.removeFirst();
        }
        int n = mThermalHistory.size();
        if (n == 0) return new int[]{status, 0};
        long[] v = new long[n];
        int i = 0;
        for (long[] e : mThermalHistory) v[i++] = e[1];
        java.util.Arrays.sort(v);
        return new int[]{(int) v[(n - 1) / 2], n};
    }

    @NonNull
    private Map<Integer, Long> sampleCpuTicks() {
        Map<Integer, Long> map = new HashMap<>(400);
        Map<Integer, Integer> ppid = new HashMap<>(400);
        Map<Integer, Long> start = new HashMap<>(400);
        int usap = 0;
        List<String> systemLines = Collections.emptyList();
        try {
            // Fork (白い熊, 2026-12-13): the whole-phone figures ride on the same shell call.
            Runner.Result r = Runner.runCommand("cat /proc/[0-9]*/stat 2>/dev/null" + CpuLoad.SHELL_TAIL);
            if (r == null) {
                mPpid = ppid;
                mStart = start;
                return map;
            }
            List<String> out = r.getOutputAsList();
            int sys = out.indexOf(CpuLoad.SYSTEM_SECTION);
            List<String> procLines = sys >= 0 ? out.subList(0, sys) : out;
            if (sys >= 0) systemLines = out.subList(sys + 1, out.size());
            for (String line : procLines) {
                int open = line.indexOf('(');
                int close = line.lastIndexOf(')');
                if (open < 0 || close < 0 || close < open) continue;
                int pid;
                try {
                    pid = Integer.parseInt(line.substring(0, open).trim());
                } catch (NumberFormatException e) {
                    continue;
                }
                // Fields after "pid (comm)": [0]=state, [1]=ppid, … [11]=utime,
                // [12]=stime, … [19]=starttime (proc stat field 22).
                String comm = line.substring(open + 1, close);
                if ("usap64".equals(comm) || "usap32".equals(comm)) usap++;
                String[] f = line.substring(close + 1).trim().split("\\s+");
                if (f.length < 13) continue;
                try {
                    map.put(pid, Long.parseLong(f[11]) + Long.parseLong(f[12]));
                    ppid.put(pid, Integer.parseInt(f[1]));
                    if (f.length > 19) start.put(pid, Long.parseLong(f[19]));
                } catch (NumberFormatException ignore) {
                }
            }
        } catch (Throwable ignore) {
        }
        mPpid = ppid;
        mStart = start;
        mUsapCount = usap;
        if (!map.isEmpty()) mCpuLoad.addSample(map, systemLines);
        return map;
    }

    /** Process age in seconds from /proc start time, or 0 if unknown. */
    private double ageSec(int pid) {
        Long st = mStart.get(pid);
        if (st == null) return 0;
        double age = SystemClock.elapsedRealtime() / 1000.0 - st / (double) CLK_TCK;
        return age > 0 ? age : 0;
    }

    /**
     * Packages that are actively in use — the foreground/top app(s) (multiple on
     * the foldable in split-screen) and any process hosting a live foreground
     * service (media, navigation, recorder, sync). Cached for {@link #ACTIVE_TTL_MS}
     * because the two {@code dumpsys} parses are heavier than the per-tick read and
     * the answer changes slowly. Best-effort: a parse failure just yields fewer
     * protections (the prior behaviour), never a crash.
     */
    @NonNull
    private Set<String> activePackages() {
        long now = SystemClock.elapsedRealtime();
        if (mActivePkgsMs != 0 && now - mActivePkgsMs < ACTIVE_TTL_MS) return mActivePkgs;
        mActivePkgs = gatherActivePackages();
        mActivePkgsMs = now;
        return mActivePkgs;
    }

    // u<USER_ID> <pkg>/<activity> — captures the package of a resumed activity.
    private static final Pattern RESUMED_PKG = Pattern.compile("u\\d+\\s+([\\w.]+)/");

    @NonNull
    private Set<String> gatherActivePackages() {
        Set<String> active = new HashSet<>();
        // Foreground services: walk each ServiceRecord block in `dumpsys activity
        // services`; a block carrying `isForeground=true` protects its package.
        try {
            Runner.Result r = Runner.runCommand("dumpsys activity services 2>/dev/null");
            if (r != null && r.isSuccessful()) {
                String curPkg = null;
                for (String line : r.getOutputAsList()) {
                    String t = line.trim();
                    if (t.startsWith("* ServiceRecord{")) {
                        curPkg = null;
                    } else if (t.startsWith("packageName=")) {
                        curPkg = t.substring("packageName=".length()).trim();
                    } else if (curPkg != null && t.contains("isForeground=true")) {
                        active.add(curPkg);
                    }
                }
            }
        } catch (Throwable ignore) {
        }
        // Foreground / top app(s): every resumed activity in `dumpsys activity
        // activities` (more than one when split across the fold).
        try {
            Runner.Result r = Runner.runCommand("dumpsys activity activities 2>/dev/null");
            if (r != null && r.isSuccessful()) {
                for (String line : r.getOutputAsList()) {
                    if (!line.contains("ResumedActivity")) continue;
                    Matcher m = RESUMED_PKG.matcher(line);
                    if (m.find()) active.add(m.group(1));
                }
            }
        } catch (Throwable ignore) {
        }
        return active;
    }

    // "/proc/<pid>/cmdline" → pid.
    private static final Pattern PROC_PID = Pattern.compile("/proc/(\\d+)/cmdline");

    /**
     * Pids of our privilege roots, read straight from {@code /proc/*​/cmdline} —
     * NOT from {@link ProcessParser}, whose fields don't expose our package for the
     * uid-2000 {@code :priv:0} server (its {@code comm} is "main"). Any process
     * whose cmdline carries our package or "shizuku" is a root; the classifier then
     * protects its whole subtree. Always includes our own pid as a backstop.
     */
    @NonNull
    private Set<Integer> grepOurRootPids() {
        Set<Integer> roots = new HashSet<>();
        roots.add(android.os.Process.myPid());
        try {
            Runner.Result r = Runner.runCommand(
                    "grep -la -e " + BuildConfig.APPLICATION_ID
                            + " -e shizuku -e am_local_server /proc/[0-9]*/cmdline 2>/dev/null");
            if (r != null && r.isSuccessful()) {
                for (String line : r.getOutputAsList()) {
                    Matcher m = PROC_PID.matcher(line);
                    if (m.find()) {
                        try {
                            roots.add(Integer.parseInt(m.group(1)));
                        } catch (NumberFormatException ignore) {
                        }
                    }
                }
            }
        } catch (Throwable ignore) {
        }
        return roots;
    }

    /** Accurate per-process footprint: PSS from {@code dumpsys meminfo} when known, else RSS. */
    private long memBytesFor(@NonNull ProcessItem p) {
        Long pss = mPss.get(p.pid);
        return pss != null ? pss : p.getMemory();
    }

    @NonNull
    private Map<Integer, Long> pssMemory() {
        long now = SystemClock.elapsedRealtime();
        if (mPssMs != 0 && now - mPssMs < PSS_TTL_MS) return mPss;
        mPss = samplePss();
        mPssMs = now;
        return mPss;
    }

    // "   707,250K: name (pid 914 / activities)" → group 1 = PSS kB, group 2 = name, group 3 = pid.
    private static final Pattern PSS_LINE = Pattern.compile("^\\s*([\\d,]+)K:\\s+(.*?)\\s+\\(pid\\s+(\\d+)");

    @NonNull
    private Map<Integer, Long> samplePss() {
        Map<Integer, Long> map = new HashMap<>(256);
        long allocator = -1;
        try {
            Runner.Result r = Runner.runCommand("dumpsys meminfo 2>/dev/null");
            if (r == null || !r.isSuccessful()) return map;
            boolean inSection = false;
            for (String line : r.getOutputAsList()) {
                if (!inSection) {
                    if (line.contains("Total PSS by process")) inSection = true;
                    continue;
                }
                String t = line.trim();
                if (t.isEmpty() || t.startsWith("Total ")) break;  // section ends
                Matcher m = PSS_LINE.matcher(line);
                if (m.find()) {
                    try {
                        long kb = Long.parseLong(m.group(1).replace(",", ""));
                        map.put(Integer.parseInt(m.group(3)), kb * 1024L);
                        // Fork: the graphics buffer allocator HAL holds every app's
                        // GPU buffers on their behalf — the health header's headline.
                        if (m.group(2).contains("graphics.allocator")) {
                            allocator = Math.max(allocator, 0) + kb * 1024L;
                        }
                    } catch (NumberFormatException ignore) {
                    }
                }
            }
        } catch (Throwable ignore) {
        }
        if (!map.isEmpty()) mAllocatorPss = allocator;
        return map;
    }

    /** Fast half of the health header — cheap reads, every refresh, load thread only. */
    private void publishHealth(@NonNull Context ctx, @Nullable SystemHealth.Load load) {
        long now = SystemClock.elapsedRealtime();
        long[] mem = SystemHealth.readMeminfo();
        long[] vm = SystemHealth.readVmstat();
        // Fork (白い熊, 2026-12-13): the app cannot read /proc/vmstat on this phone (the pills said
        // "—/s" for ever) — take the shell's copy from the stat batch.
        long[] shellVm = mCpuLoad.vmstat();
        if (vm[0] < 0) vm[0] = shellVm[0];
        if (vm[1] < 0) vm[1] = shellVm[1];
        double refault = Double.NaN, majflt = Double.NaN;
        if (mPrevVm != null && now > mPrevVmMs) {
            double dt = (now - mPrevVmMs) / 1000.0;
            if (vm[0] >= 0 && mPrevVm[0] >= 0) refault = Math.max(0, vm[0] - mPrevVm[0]) / dt;
            if (vm[1] >= 0 && mPrevVm[1] >= 0) majflt = Math.max(0, vm[1] - mPrevVm[1]) / dt;
        }
        mPrevVm = vm;
        mPrevVmMs = now;
        long alloc = mAllocatorPss;
        if (alloc >= 0 && mAllocatorBaseline < 0) mAllocatorBaseline = alloc;
        SystemHealth h = new SystemHealth(now, mem[0] << 10, mem[1] << 10, refault, majflt,
                SystemHealth.readThermalStatus(ctx), alloc,
                alloc >= 0 && mAllocatorBaseline >= 0 ? alloc - mAllocatorBaseline : 0,
                mObjectsSampled, mSuspects, load);
        mLastHealth = h;
        mHealth.postValue(h);
    }

    /**
     * Fork (白い熊, 2026-12-13): the whole-phone load for the header, and the notes on the rows that
     * drive the compositor (the live wallpaper, apps holding overlay windows). Load thread only.
     */
    @NonNull
    private SystemHealth.Load buildLoad(@NonNull Context ctx, @NonNull List<Row> rows) {
        double self = Double.NaN;
        double compositor = Double.NaN;
        for (Row r : rows) {
            if (r.isSelf && !Double.isNaN(r.cpuFig.avg)) self = (Double.isNaN(self) ? 0 : self) + r.cpuFig.avg / 100.0;
            if ("surfaceflinger".equals(r.title) && !Double.isNaN(r.cpuFig.avg)) compositor = r.cpuFig.avg;
        }
        String wpPkg = mCpuLoad.wallpaperPackage(ctx);
        String wpLabel = null;
        double wpPct = Double.NaN;
        boolean compositorShown = !Double.isNaN(compositor) && compositor >= SystemHealth.COMPOSITOR_SHOWN_PCT;
        Map<String, Integer> overlays = mCpuLoad.overlays(compositorShown);
        List<Pair<String, Integer>> overlayRows = new ArrayList<>();
        Set<String> overlayPkgs = new HashSet<>();
        for (Row r : rows) {
            String pkg = (r.item instanceof AppProcessItem && r.cls.method != ProcessClassifier.METHOD_SIGKILL)
                    ? ((AppProcessItem) r.item).packageInfo.packageName : null;
            if (pkg == null) continue;
            String note = null;
            if (pkg.equals(wpPkg)) {
                wpLabel = r.title;
                wpPct = r.cpuFig.avg;
                note = ctx.getString(io.github.muntashirakon.AppManager.R.string.monitor_note_wallpaper);
            }
            Integer n = compositorShown ? overlays.get(pkg) : null;
            // An app can have more than one row (e.g. a process in another state) — list it once.
            if (n != null && n > 0 && overlayPkgs.add(pkg)) {
                String o = ctx.getResources().getQuantityString(
                        io.github.muntashirakon.AppManager.R.plurals.monitor_note_overlays, n, n);
                note = note == null ? o : note + " · " + o;
                overlayRows.add(new Pair<>(r.title, n));
            }
            if (note != null) r.note = note;
        }
        Collections.sort(overlayRows, (a, b) -> Integer.compare(b.second, a.second));
        List<String> overlayList = new ArrayList<>();
        for (Pair<String, Integer> o : overlayRows) {
            overlayList.add(ctx.getResources().getQuantityString(
                    io.github.muntashirakon.AppManager.R.plurals.monitor_overlay_item, o.second, o.first, o.second));
        }
        // The five heaviest by the 30-second average, this screen excluded — the CPU pill's dialog.
        List<Row> byAvg = new ArrayList<>();
        for (Row r : rows) if (!r.isSelf && !Double.isNaN(r.cpuFig.avg)) byAvg.add(r);
        Collections.sort(byAvg, (a, b) -> Double.compare(b.cpuFig.avg, a.cpuFig.avg));
        List<String> top = new ArrayList<>();
        for (int i = 0; i < byAvg.size() && i < 5; i++) {
            Row r = byAvg.get(i);
            top.add(r.title + ": " + pct(r.cpuFig.avg));
        }
        long[] storage = CpuLoad.storage();
        int thermal = SystemHealth.readThermalStatus(ctx);
        mCpuLoad.updateStanding(ctx, thermal);
        List<CpuLoad.Sensor> sensorList = mCpuLoad.sensors(thermal);
        CpuLoad.Sensor hottest = CpuLoad.hottest(sensorList);
        // Fork (白い熊, 2026-12-27): the status follows the CPU clusters, which jump from 35 to 80 °C
        // and back within seconds — judge the heat on what lasted, and on the casing.
        int[] lasting = thermalLasting(thermal);
        CpuLoad.Sensor skin = null;
        for (CpuLoad.Sensor se : sensorList) {
            if (se.type == 3 && (skin == null || se.celsius > skin.celsius)) skin = se;
        }
        Row topRow = byAvg.isEmpty() ? null : byAvg.get(0);
        // Fork (+155): 自由作業盤's charging animation — its own processes and the compositor that
        // draws its overlays. The verdict leaves them out while the phone charges.
        double anim = 0;
        Row topOther = null;
        for (Row r : byAvg) {
            boolean isAnim = "surfaceflinger".equals(r.title)
                    || (r.item instanceof AppProcessItem
                    && SystemHealth.CHARGING_ANIMATION_PKG.equals(((AppProcessItem) r.item).packageInfo.packageName));
            if (isAnim) anim += r.cpuFig.avg / 100.0;
            else if (topOther == null) topOther = r;
        }
        SystemHealth.Load load = new SystemHealth.Load(mCpuLoad.busyCoresAvg(), self, mCpuLoad.cores(), mCpuLoad.windowSec(),
                mCpuLoad.mostCapped(), mCpuLoad.mostThrottled(), thermal, mCpuLoad.policies(), storage[0], storage[1], compositor,
                wpLabel, wpPct, overlayList, top,
                topRow != null ? topRow.item.pid : -1, topRow != null ? topRow.title : null,
                topRow != null ? topRow.cpuFig.avg : Double.NaN, hottest);
        load.animCores = anim;
        load.thermalLasting = lasting[0];
        load.thermalSamples = lasting[1];
        load.skin = skin;
        load.otherPid = topOther != null ? topOther.item.pid : -1;
        load.otherLabel = topOther != null ? topOther.title : null;
        load.otherPct = topOther != null ? topOther.cpuFig.avg : Double.NaN;
        return load;
    }

    /** Slow half — per-app Activity/window/GPU counts, once per OBJECTS_TTL_MS, own thread. */
    private void maybeSampleObjects(@NonNull Context ctx) {
        long now = SystemClock.elapsedRealtime();
        if (mObjectsMs != 0 && now - mObjectsMs < OBJECTS_TTL_MS) return;
        if (!mObjectsBusy.compareAndSet(false, true)) return;
        mObjectsMs = now;
        ThreadUtils.postOnBackgroundThread(() -> {
            try {
                Runner.Result r = Runner.runCommand("dumpsys meminfo --checkin 2>/dev/null");
                if (r == null || !r.isSuccessful()) return;
                List<SystemHealth.AppObjects> objs = SystemHealth.parseCheckin(r.getOutputAsList());
                if (objs.isEmpty()) return;  // unreadable shape — keep what we had
                PackageManager pm = ctx.getPackageManager();
                List<SystemHealth.Suspect> out = new ArrayList<>();
                Set<Integer> alive = new HashSet<>();
                for (SystemHealth.AppObjects o : objs) {
                    alive.add(o.pid);
                    Long base = mGfxBaseline.get(o.pid);
                    if (base == null) {
                        mGfxBaseline.put(o.pid, o.graphicsBytes);
                        base = o.graphicsBytes;
                    }
                    long growth = Math.max(0, o.graphicsBytes - base);
                    boolean flag = o.activities - o.windows >= SystemHealth.ACTIVITY_LEAK_EXCESS
                            || o.graphicsBytes >= SystemHealth.GRAPHICS_HIGH_BYTES
                            || growth >= SystemHealth.GRAPHICS_GROWTH_BYTES;
                    if (!flag) continue;
                    out.add(new SystemHealth.Suspect(o.pid, o.processName, processLabel(pm, o.processName),
                            o.activities, o.windows, o.views, o.graphicsBytes, growth, o.pssBytes));
                }
                mGfxBaseline.keySet().retainAll(alive);  // a recycled pid starts fresh
                // Genuine leaks first (the unambiguous finding), heavy-but-steady apps after, each by GPU memory.
                Collections.sort(out, (a, b) -> {
                    if (a.isLeak() != b.isLeak()) return a.isLeak() ? -1 : 1;
                    return Long.compare(b.graphicsBytes, a.graphicsBytes);
                });
                mSuspects = out;
                mObjectsSampled = true;
                SystemHealth h = mLastHealth;
                if (h != null) {
                    h = h.withSuspects(out);
                    mLastHealth = h;
                    mHealth.postValue(h);
                }
            } catch (Throwable ignore) {
            } finally {
                mObjectsBusy.set(false);
            }
        });
    }

    @NonNull
    private String processLabel(@NonNull PackageManager pm, @NonNull String processName) {
        int colon = processName.indexOf(':');
        String pkg = colon > 0 ? processName.substring(0, colon) : processName;
        String label = mLabelCache.get(pkg);
        if (label == null) {
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES
                        | PackageManager.MATCH_DISABLED_COMPONENTS);
                CharSequence l = ai.loadLabel(pm);
                label = !TextUtils.isEmpty(l) ? l.toString() : pkg;
            } catch (Throwable t) {
                label = pkg;
            }
        }
        return colon > 0 ? label + " (" + processName.substring(colon) + ")" : label;
    }

    @NonNull
    private String labelFor(@NonNull PackageInfo pi, @NonNull PackageManager pm) {
        String cached = mLabelCache.get(pi.packageName);
        if (cached != null) return cached;
        CharSequence lbl = pi.applicationInfo != null ? pi.applicationInfo.loadLabel(pm) : null;
        String label = !TextUtils.isEmpty(lbl) ? lbl.toString() : pi.packageName;
        mLabelCache.put(pi.packageName, label);
        return label;
    }

    @NonNull
    private static String comm(@NonNull ProcessItem p) {
        String[] args = p.getCommandlineArgs();
        String first = (args.length > 0 && !TextUtils.isEmpty(args[0])) ? args[0] : p.name;
        if (first == null) return "?";
        int slash = first.lastIndexOf('/');
        String base = slash >= 0 ? first.substring(slash + 1) : first;
        return TextUtils.isEmpty(base) ? first : base;
    }

    @Nullable
    private String activeImePackage() {
        try {
            String s = Settings.Secure.getString(getApplication().getContentResolver(),
                    Settings.Secure.DEFAULT_INPUT_METHOD);
            if (!TextUtils.isEmpty(s) && s.contains("/")) {
                return s.substring(0, s.indexOf('/'));
            }
        } catch (Throwable ignore) {
        }
        return null;
    }
}
