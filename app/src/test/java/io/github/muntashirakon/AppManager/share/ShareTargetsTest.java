// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.share;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class ShareTargetsTest {
    @Test
    public void appsNotShownStayBehindTheOneTheyFollowed() {
        assertEquals(Arrays.asList("x", "c", "a", "y", "b"),
                ShareTargets.merge(Arrays.asList("x", "a", "y", "b", "c"), Arrays.asList("c", "a", "b")));
    }

    @Test
    public void aNewDestinationKeepsThePlace() {
        assertEquals(Arrays.asList("a", "new", "c"), ShareTargets.moved(Arrays.asList("a", "old", "c"), "old", "new"));
        assertEquals(Arrays.asList("a", "b"), ShareTargets.moved(Arrays.asList("a", "b"), "b", "b"));
        assertEquals(Arrays.asList("new", "a"), ShareTargets.moved(Arrays.asList("a"), null, "new"));
    }

    @Test
    public void firstOrderIsWhatIsShown() {
        assertEquals(Arrays.asList("b", "a"), ShareTargets.merge(Collections.emptyList(), Arrays.asList("b", "a")));
    }
}
