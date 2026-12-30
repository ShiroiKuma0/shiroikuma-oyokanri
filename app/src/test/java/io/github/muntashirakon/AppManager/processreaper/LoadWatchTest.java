// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.processreaper;

import static org.junit.Assert.assertEquals;

import android.util.SparseIntArray;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;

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
}
