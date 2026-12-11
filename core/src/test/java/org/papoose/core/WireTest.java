// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.mock.MockArchiveStore;
import org.papoose.core.mock.MockBundleStore;
import org.papoose.core.mock.MockStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** */
public class WireTest {
    private ExecutorService executorService;
    private Papoose mockFramework;

    @Test
    public void testMatch() throws Exception {
        Set<String> packages = new HashSet<>();
        packages.add("com.acme");

        ExportDescription description =
                new ExportDescription(packages, Collections.<String, Object>emptyMap());

        BundleController mockBundleController =
                new BundleController(mockFramework, new MockBundleStore(1, "mock:location"));
        Wire test =
                new Wire(
                        "com.acme",
                        description,
                        new BundleGeneration(mockBundleController, new MockArchiveStore()));

        Assert.assertTrue(test.validFor("com/acme/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/oops/Dynamite.class"));
        Assert.assertTrue(test.validFor("com/acme/Anvil.class"));

        description.setInclude(Collections.singletonList(new String[] {"Dynamite.class"}));

        Assert.assertTrue(test.validFor("com/acme/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/oops/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/Anvil.class"));

        description.setInclude(Collections.singletonList(new String[] {"Dynam", ""}));

        Assert.assertTrue(test.validFor("com/acme/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/oops/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/Anvil.class"));

        description.setInclude(Collections.singletonList(new String[] {"", "nam", ""}));

        Assert.assertTrue(test.validFor("com/acme/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/oops/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/Anvil.class"));

        description.setInclude(Collections.<String[]>emptyList());
        description.setExclude(Collections.singletonList(new String[] {"Dynamite.class"}));

        Assert.assertFalse(test.validFor("com/acme/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/oops/Dynamite.class"));
        Assert.assertTrue(test.validFor("com/acme/Anvil.class"));

        description.setExclude(Collections.singletonList(new String[] {"Dynam", ""}));

        Assert.assertFalse(test.validFor("com/acme/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/oops/Dynamite.class"));
        Assert.assertTrue(test.validFor("com/acme/Anvil.class"));

        description.setExclude(Collections.singletonList(new String[] {"", "nam", ""}));

        Assert.assertFalse(test.validFor("com/acme/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/oops/Dynamite.class"));
        Assert.assertTrue(test.validFor("com/acme/Anvil.class"));

        description.setInclude(Collections.singletonList(new String[] {"Dynamite"}));

        Assert.assertFalse(test.validFor("com/acme/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/oops/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/Anvil.class"));

        description.setInclude(Collections.singletonList(new String[] {"Dynam", ""}));

        Assert.assertFalse(test.validFor("com/acme/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/oops/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/Anvil.class"));

        description.setInclude(Collections.singletonList(new String[] {"", "nam", ""}));

        Assert.assertFalse(test.validFor("com/acme/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/oops.Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/Anvil.class"));

        List<String[]> included = new ArrayList<>();
        included.add(new String[] {"", "nam", ""});
        included.add(new String[] {"", "vi", ""});
        description.setInclude(included);

        Assert.assertFalse(test.validFor("com/acme/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/oops/Dynamite.class"));
        Assert.assertTrue(test.validFor("com/acme/Anvil.class"));

        List<String[]> excluded = new ArrayList<>();
        excluded.add(new String[] {"", "nam", ""});
        excluded.add(new String[] {"", "vi", ""});
        description.setExclude(excluded);

        Assert.assertFalse(test.validFor("com/acme/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/oops/Dynamite.class"));
        Assert.assertFalse(test.validFor("com/acme/Anvil.class"));
        Assert.assertFalse(test.validFor("com/acme/Spring.class"));
    }

    @Before
    public void setUp() {
        executorService =
                new ThreadPoolExecutor(5, 5, 60, TimeUnit.SECONDS, new PriorityBlockingQueue<>());
        mockFramework = new Papoose(new MockStore(), executorService, new Properties());
    }

    @After
    public void tearDown() {
        executorService.shutdownNow();

        executorService = null;
        mockFramework = null;
    }
}
