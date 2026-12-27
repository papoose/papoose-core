// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.osgi.framework.Bundle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Tests {@link BundleGeneration}. */
public class BundleGenerationTest {
    @Test
    public void isResolvedIsFalseOnlyForInstalledAndUninstalled() {
        assertResolved(Bundle.UNINSTALLED, false);
        assertResolved(Bundle.INSTALLED, false);
        assertResolved(Bundle.RESOLVED, true);
        assertResolved(Bundle.STARTING, true);
        assertResolved(Bundle.STOPPING, true);
        assertResolved(Bundle.ACTIVE, true);
    }

    private static void assertResolved(int state, boolean expected) {
        BundleGeneration generation = new BundleGeneration(null, null);
        generation.setState(state);

        assertEquals("state " + state, expected, generation.isResolved());
    }

    @Test
    public void fragmentsCanChangeDuringAnIteration() {
        BundleGeneration host = new BundleGeneration(null, null);
        FragmentGeneration first = new FragmentGeneration(null, null);
        FragmentGeneration second = new FragmentGeneration(null, null);
        host.getFragments().add(first);
        host.getFragments().add(second);

        List<FragmentGeneration> seen = new ArrayList<>();
        for (FragmentGeneration fragment : host.getFragments()) {
            seen.add(fragment);
            host.getFragments().clear();
        }

        assertEquals(Arrays.asList(first, second), seen);
        assertTrue(host.getFragments().isEmpty());
    }

    @Test
    public void requiredBundlesCanChangeDuringAnIteration() {
        BundleGeneration requiring = new BundleGeneration(null, null);
        BundleGeneration first = new BundleGeneration(null, null);
        BundleGeneration second = new BundleGeneration(null, null);
        requiring.getRequiredBundles().add(first);
        requiring.getRequiredBundles().add(second);

        List<BundleGeneration> seen = new ArrayList<>();
        for (BundleGeneration required : requiring.getRequiredBundles()) {
            seen.add(required);
            requiring.getRequiredBundles().clear();
        }

        assertEquals(2, seen.size());
        assertSame(first, seen.get(0));
        assertSame(second, seen.get(1));
        assertTrue(requiring.getRequiredBundles().isEmpty());
    }
}
