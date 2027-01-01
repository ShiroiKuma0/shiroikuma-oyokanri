// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.processreaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.util.SparseIntArray;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;
import java.util.List;

// Fork: the owner of a sandboxed process, from lines the Mate XT printed on 2026-12-30.
@RunWith(RobolectricTestRunner.class)
public class LoadWatchTest {
    @Test
    public void ownersOfIsolatedProcesses() {
        SparseIntArray owners = LoadWatch.parseOwners(Arrays.asList(
                "  *APP* UID 99748 ProcessRecord{cfb5211 32700:com.huawei.webview:sandboxed_process0:org.chromium.content.app.SandboxedProcessService0:0/u0a243i748}",
                "    Proc #13: prcp   F/ /FGS  -CMN  t: 0 26049:com.huawei.webview:sandboxed_process0:org.chromium.content.app.SandboxedProcessService0:0/u0a204i967 (service)",
                "    PID #26049: ProcessRecord{c230d0b 26049:com.huawei.webview:sandboxed_process0:org.chromium.content.app.SandboxedProcessService0:0/u0a204i967}",
                "  *APP* UID 10216 ProcessRecord{19befc5 14879:shiroikuma.kako:sandboxed_tab_disable_art_image_24/u0a216}",
                "  PID USER        [%CPU] RES     TIME+ ARGS"));
        assertEquals(2, owners.size());
        assertEquals(10243, owners.get(32700, -1));
        assertEquals(10204, owners.get(26049, -1));
    }

    /** /proc/stat of two cores; idle and iowait must not matter. */
    private static long[] stat(long user, long idle0, long idle1) {
        return CpuLoad.parseStat(Arrays.asList(
                "cpu  " + user + " 10 20 " + (idle0 + idle1) + " 7 3 2 1 0 0",
                "cpu0 " + user + " 10 20 " + idle0 + " 7 3 2 1 0 0",
                "cpu1 0 0 0 " + idle1 + " 0 0 0 0 0 0"));
    }

    @Test
    public void busyTimeLeavesOutIdleAndIowait() {
        assertEquals(1036, stat(1000, 500_000, 9_000)[0]);
        assertEquals(2, stat(1000, 500_000, 9_000)[1]);
        // A sleep set cpu1's idle back to almost nothing.
        assertEquals(1036, stat(1000, 500_100, 3)[0]);
    }

    @Test
    public void aPhoneThatKeepsFallingAsleepIsNotBusy() {
        // The false alarm of 2026-12-30 23:04: awake for seconds at a time, half a core at work.
        LoadWatch.Meter m = new LoadWatch.Meter();
        long el = 1_000_000, up = 500_000, user = 1000;
        m.add(stat(user, 500_000, 9_000)[0], 12, el, up);
        for (int i = 0; i < 6; i++) {
            el += 35_000;
            up += 15_000;
            user += 750;
            m.add(stat(user, 500_000 + i * 700, 3)[0], 12, el, up);
            assertEquals(0.5, m.cores, 0.01);
            assertEquals(20_000, m.sleptMs);
            assertFalse(m.busyNow);
            assertFalse(m.heavy);
        }
    }

    @Test
    public void lastingLoadIsStillCaught() {
        LoadWatch.Meter m = new LoadWatch.Meter();
        m.add(0, 12, 1_000_000, 500_000);
        m.add(7_500, 12, 1_015_000, 515_000);  // five cores for 15 s
        assertEquals(5.0, m.cores, 0.01);
        assertTrue(m.busyNow);
        assertFalse(m.heavy);
        m.add(15_000, 12, 1_030_000, 530_000);
        assertTrue(m.heavy);
    }

    @Test
    public void sleepStartsTheCountAgain() {
        LoadWatch.Meter m = new LoadWatch.Meter();
        m.add(0, 12, 1_000_000, 500_000);
        m.add(7_500, 12, 1_015_000, 515_000);
        m.add(15_000, 12, 1_050_000, 530_000);  // busy, but asleep for 20 s in between
        assertTrue(m.busyNow);
        assertFalse(m.heavy);
        m.add(22_500, 12, 1_065_000, 545_000);
        assertFalse(m.heavy);
        m.add(30_000, 12, 1_080_000, 560_000);
        assertTrue(m.heavy);
    }

    @Test
    public void theProcessListCarriesItsOwnTime() {
        assertEquals(" listFrom=23:05:06 listTo=23:05:09 listScreen=1", LoadWatch.listSpan(Arrays.asList(
                "@@FROM@@ 23:05:06", "  PID USER", "@@THREADS@@", "@@TO@@ 23:05:09", "  mWakefulness=Awake")));
        assertEquals(" listFrom=? listTo=? listScreen=?", LoadWatch.listSpan(Arrays.asList("@@THREADS@@")));
    }

    @Test
    public void theAverageRanksTheApps() {
        LoadWatch.Window w = new LoadWatch.Window();
        String cpu = "cpu  %d 0 0 0 0 0 0 0 0 0", cpu0 = "cpu0 0 0 0 0 0 0 0 0 0 0", cpu1 = "cpu1 0 0 0 0 0 0 0 0 0 0";
        String owner = "PID #300: ProcessRecord{c230d0b 300:com.huawei.webview:sandboxed_process0:x:0/u0a366i971}";
        assertTrue(w.add(Arrays.asList(String.format(cpu, 0), cpu0, cpu1, "  PID     TIME+ ARGS",
                "  100   7:44.06 shiroikuma.ongaku", " 200   2:40.98 shiroikuma.chizu"), 1_000_000, 500_000));
        assertTrue(Double.isNaN(w.cores()));
        assertTrue(w.ranked().isEmpty());
        // First half: the music leads. A renderer works, and is gone by the third sample.
        assertTrue(w.add(Arrays.asList(String.format(cpu, 1500), cpu0, cpu1,
                "  100   7:55.06 shiroikuma.ongaku", " 200   2:50.98 shiroikuma.chizu",
                "  300   0:06.00 com.huawei.webview:sandboxed_process0:x:0", "  400   0:09.00 top -b", owner),
                1_015_000, 515_000));
        assertTrue(w.add(Arrays.asList(String.format(cpu, 4500), cpu0, cpu1,
                "  100   8:02.06 shiroikuma.ongaku", " 200   3:16.98 shiroikuma.chizu -x"), 1_030_000, 530_000));
        assertEquals(30_000, w.spanMs());
        assertEquals(1.5, w.cores(), 0.001);
        List<LoadWatch.Usage> r = w.ranked();
        assertEquals(3, r.size());
        assertEquals("shiroikuma.chizu", r.get(0).name);
        assertEquals(120.0, r.get(0).pct, 0.01);
        assertEquals(60.0, r.get(1).pct, 0.01);
        assertEquals(20.0, r.get(2).pct, 0.01);
        assertEquals(10366, r.get(2).ownerUid);
        // A fourth sample drops the first; no process times at all empties the window.
        assertTrue(w.add(Arrays.asList(String.format(cpu, 4500), cpu0, " 200   3:16.98 shiroikuma.chizu"),
                1_045_000, 545_000));
        assertEquals(30_000, w.spanMs());
        assertFalse(w.add(Arrays.asList(""), 1_060_000, 560_000));
        assertEquals(0, w.spanMs());
    }

    @Test
    public void anOrdinaryDriveIsNotAnAlarm() {
        assertTrue(LoadWatch.speaksOfLoad(true, false, 3.1));
        assertTrue(LoadWatch.speaksOfLoad(true, false, Double.NaN));
        assertFalse(LoadWatch.speaksOfLoad(true, true, 4.4));
        assertFalse(LoadWatch.speaksOfLoad(true, true, Double.NaN));
        assertTrue(LoadWatch.speaksOfLoad(true, true, 6.2));
        assertFalse(LoadWatch.speaksOfLoad(false, true, 6.2));
    }

    @Test
    public void theCarSessionIsReadFromItsService() {
        assertTrue(LoadWatch.isCarSession(Arrays.asList("cpu 1", "@@CAR@@", "    isForeground=true foregroundId=5")));
        assertFalse(LoadWatch.isCarSession(Arrays.asList("cpu 1", "@@CAR@@")));
        assertFalse(LoadWatch.isCarSession(Arrays.asList("isForeground=true")));
    }
}
