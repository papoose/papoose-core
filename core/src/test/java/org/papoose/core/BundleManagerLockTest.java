// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.BundleException;
import org.papoose.core.mock.MockBundleStore;
import org.papoose.core.mock.MockStore;

import java.util.Properties;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/** Tests how {@link BundleManager} operations fail when they cannot take the generation lock. */
public class BundleManagerLockTest {
    private Papoose papoose;
    private BundleManager manager;
    private BundleController bundle;
    private BundleGeneration generation;

    @Before
    public void setUp() throws Exception {
        papoose =
                new Papoose(new MockStore(), new ScheduledThreadPoolExecutor(1), new Properties());
        papoose.start();

        manager = papoose.getBundleManager();
        bundle = new BundleController(papoose, new MockBundleStore(1, "mock:location"));
        generation = new BundleGeneration(bundle, null);
        bundle.setCurrentGeneration(generation);
    }

    @After
    public void tearDown() throws Exception {
        papoose.stop();
        papoose.waitForStop(0);
    }

    @Test
    public void interruptedPerformActivationThrowsBundleException() {
        assertInterruptGivesBundleException(() -> manager.performActivation(generation));
    }

    @Test
    public void interruptedBeginStopThrowsBundleException() {
        assertInterruptGivesBundleException(() -> manager.beginStop(generation, 0));
    }

    @Test
    public void interruptedUninstallThrowsBundleException() {
        assertInterruptGivesBundleException(() -> manager.uninstall(bundle));
    }

    @Test
    public void interruptedPerformActivationKeepsLockOfCaller() {
        ReentrantReadWriteLock lock = (ReentrantReadWriteLock) generation.getLock();
        lock.writeLock().lock();

        assertInterruptGivesBundleException(() -> manager.performActivation(generation));

        assertTrue(lock.isWriteLockedByCurrentThread());
        lock.writeLock().unlock();
    }

    /**
     * Runs an operation on an interrupted thread. The operation must throw a {@link
     * BundleException} and keep the interrupt status. This method clears the interrupt status.
     */
    private static void assertInterruptGivesBundleException(Operation operation) {
        boolean interrupted;
        Thread.currentThread().interrupt();
        try {
            operation.run();
            fail("BundleException expected");
        } catch (BundleException expected) {
            assertTrue(expected.getCause() instanceof InterruptedException);
        } finally {
            interrupted = Thread.interrupted();
        }

        assertTrue(interrupted);
    }

    /** An operation of the bundle manager. */
    private interface Operation {
        void run() throws BundleException;
    }
}
