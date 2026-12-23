// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.papoose.core.mock.MockArchiveStore;
import org.papoose.core.mock.MockBundleStore;
import org.papoose.core.mock.MockStore;

import java.security.AllPermission;
import java.security.Permissions;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Tests the permissions of a bundle that has no permissions of its own. */
public class BundlePermissionCollectionTest {
    private ExecutorService executorService;
    private Papoose framework;

    @Before
    public void setUp() {
        executorService =
                new ThreadPoolExecutor(1, 1, 60, TimeUnit.SECONDS, new PriorityBlockingQueue<>());
        framework = new Papoose(new MockStore(), executorService, new Properties());
    }

    @After
    public void tearDown() {
        executorService.shutdownNow();
    }

    @Test
    public void bundleWithoutPermissionsAndWithoutDefaultsHasAllPermission() {
        BundleController controller =
                new BundleController(framework, new MockBundleStore(1, "mock:1"));
        BundleGeneration generation = new BundleGeneration(controller, new MockArchiveStore());
        BundlePermissionCollection collection =
                new BundlePermissionCollection(generation, new Permissions());

        assertTrue(collection.implies(new RuntimePermission("accessDeclaredMembers")));
        assertTrue(collection.implies(new AllPermission()));
    }
}
