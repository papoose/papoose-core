// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;

/** Tests {@link FragmentGeneration}. */
public class FragmentGenerationTest {
    @Test
    public void setHostMakesTheHostTheOnlyHost() {
        FragmentGeneration fragment = new FragmentGeneration(null, null);
        BundleGeneration first = new BundleGeneration(null, null);
        BundleGeneration second = new BundleGeneration(null, null);
        fragment.addHost(first);
        fragment.addHost(second);

        fragment.setHost(second);

        assertSame(second, fragment.getHost());
        assertEquals(Collections.singletonList(second), fragment.getHosts());
    }

    @Test
    public void setHostWithNullRemovesAllHosts() {
        FragmentGeneration fragment = new FragmentGeneration(null, null);
        fragment.addHost(new BundleGeneration(null, null));

        fragment.setHost(null);

        assertNull(fragment.getHost());
        assertTrue(fragment.getHosts().isEmpty());
    }
}
