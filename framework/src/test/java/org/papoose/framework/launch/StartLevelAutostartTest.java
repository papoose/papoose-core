// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;
import com.acme.fixture.activator.RecordingActivator;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.BundleException;
import org.osgi.framework.BundleListener;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.FrameworkListener;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.startlevel.StartLevel;

import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/** Tests how the Start Level service uses the autostart setting of a bundle. */
public class StartLevelAutostartTest {
    private static final int BUNDLE_LEVEL = 3;

    @Rule public final TemporaryFolder storage = new TemporaryFolder();
    @Rule public final TemporaryFolder otherStorage = new TemporaryFolder();

    private Framework framework;
    private BundleContext context;
    private StartLevel startLevel;

    @Before
    public void setUp() throws Exception {
        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();

        ServiceReference reference = context.getServiceReference(StartLevel.class.getName());
        assertNotNull(reference);
        startLevel = (StartLevel) context.getService(reference);
    }

    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 60000)
    public void startLevelIncreaseDoesNotStartTransientlyStartedBundle() throws Exception {
        setStartLevelAndWait(BUNDLE_LEVEL);
        Bundle bundle = install("eager", false);
        bundle.start(Bundle.START_TRANSIENT);
        assertEquals(Bundle.ACTIVE, bundle.getState());

        setStartLevelAndWait(BUNDLE_LEVEL - 1);
        setStartLevelAndWait(BUNDLE_LEVEL);

        assertEquals(Bundle.RESOLVED, bundle.getState());
    }

    @Test(timeout = 60000)
    public void stopOfBundleBelowStartLevelKeepsItStopped() throws Exception {
        Bundle bundle = install("eager", false);
        bundle.start();
        bundle.stop();

        setStartLevelAndWait(BUNDLE_LEVEL);

        assertNotEquals(Bundle.ACTIVE, bundle.getState());
        assertFalse(startLevel.isBundlePersistentlyStarted(bundle));
    }

    @Test(timeout = 60000)
    public void eagerStartBelowStartLevelActivatesLazyBundleWhenLevelIsMet() throws Exception {
        Bundle bundle = install("lazy", true);

        bundle.start();

        assertTrue(startLevel.isBundlePersistentlyStarted(bundle));
        assertFalse(startLevel.isBundleActivationPolicyUsed(bundle));

        setStartLevelAndWait(BUNDLE_LEVEL);

        assertEquals(Bundle.ACTIVE, bundle.getState());
    }

    @Test(timeout = 60000)
    public void policyStartBelowStartLevelWaitsForLazyActivationWhenLevelIsMet() throws Exception {
        Bundle bundle = install("lazy", true);

        bundle.start(Bundle.START_ACTIVATION_POLICY);

        assertTrue(startLevel.isBundleActivationPolicyUsed(bundle));

        BundleEvents events = BundleEvents.record(context, bundle);
        setStartLevelAndWait(BUNDLE_LEVEL);

        assertEquals(Bundle.STARTING, bundle.getState());
        assertEquals(Collections.singletonList("LAZY_ACTIVATION"), events.get());
    }

    @Test(timeout = 60000)
    public void transientStartBelowStartLevelThrowsBundleException() throws Exception {
        Bundle bundle = install("eager", false);

        try {
            bundle.start(Bundle.START_TRANSIENT);
            fail("A transient start below the start level must throw a BundleException");
        } catch (BundleException expected) {
            assertNotEquals(Bundle.ACTIVE, bundle.getState());
        }
    }

    @Test(timeout = 60000)
    public void failedTransientStartDoesNotStartBundleWhenLevelIsMet() throws Exception {
        Bundle bundle = install("eager", false);
        try {
            bundle.start(Bundle.START_TRANSIENT);
        } catch (BundleException expected) {
            // The start level of the bundle is not met.
        }

        setStartLevelAndWait(BUNDLE_LEVEL);

        assertNotEquals(Bundle.ACTIVE, bundle.getState());
    }

    @Test(timeout = 60000)
    public void startLevelDecreaseStopsBundleThatWaitsForLazyActivation() throws Exception {
        setStartLevelAndWait(BUNDLE_LEVEL);
        Bundle bundle = install("lazy", true);
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        assertEquals(Bundle.STARTING, bundle.getState());
        BundleEvents events = BundleEvents.record(context, bundle);

        setStartLevelAndWait(BUNDLE_LEVEL - 1);

        assertEquals(Bundle.RESOLVED, bundle.getState());
        assertEquals(Arrays.asList("STOPPING", "STOPPED"), events.get());
    }

    @Test(timeout = 60000)
    public void installedBundleGetsInitialBundleStartLevel() throws Exception {
        startLevel.setInitialBundleStartLevel(5);

        Bundle bundle = installPlain();

        assertEquals(5, startLevel.getBundleStartLevel(bundle));
    }

    @Test(timeout = 60000)
    public void changeOfInitialBundleStartLevelKeepsLevelOfInstalledBundle() throws Exception {
        startLevel.setInitialBundleStartLevel(5);
        Bundle bundle = installPlain();

        startLevel.setInitialBundleStartLevel(7);

        assertEquals(5, startLevel.getBundleStartLevel(bundle));
    }

    @Test(timeout = 60000)
    public void bundleStartLevelAboveActiveLevelStopsBundleAndKeepsItPersistentlyStarted()
            throws Exception {
        setStartLevelAndWait(BUNDLE_LEVEL);
        Bundle bundle = install("eager", false);
        bundle.start();
        assertEquals(Bundle.ACTIVE, bundle.getState());

        setBundleStartLevelAndWait(bundle, BUNDLE_LEVEL + 1, BundleEvent.STOPPED);

        assertEquals(Bundle.RESOLVED, bundle.getState());
        assertTrue(startLevel.isBundlePersistentlyStarted(bundle));
    }

    @Test(timeout = 60000)
    public void bundleStartLevelAtActiveLevelStartsPersistentlyStartedBundle() throws Exception {
        int activeLevel = startLevel.getStartLevel();
        Bundle bundle = install("eager", false);
        bundle.start();
        assertNotEquals(Bundle.ACTIVE, bundle.getState());

        setBundleStartLevelAndWait(bundle, activeLevel, BundleEvent.STARTED);

        assertEquals(Bundle.ACTIVE, bundle.getState());
    }

    @Test(timeout = 60000)
    public void systemBundleHasStartLevelZero() {
        Bundle systemBundle = context.getBundle();

        assertEquals(0, startLevel.getBundleStartLevel(systemBundle));
    }

    @Test(timeout = 60000)
    public void setBundleStartLevelOfSystemBundleThrowsIllegalArgumentException() {
        Bundle systemBundle = context.getBundle(0);

        try {
            startLevel.setBundleStartLevel(systemBundle, 42);
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertEquals(0, startLevel.getBundleStartLevel(systemBundle));
        }
    }

    @Test(timeout = 60000)
    public void frameworkObjectHasStartLevelZero() {
        assertEquals(0, startLevel.getBundleStartLevel(framework));
    }

    @Test(timeout = 60000)
    public void uninstalledBundleIsRejected() throws Exception {
        Bundle bundle = installPlain();
        bundle.uninstall();

        assertBundleRejected(bundle);
    }

    @Test(timeout = 60000)
    public void bundlesOfADifferentFrameworkAreRejected() throws Exception {
        Framework other = TestBundles.startFrameworkWithServices(otherStorage.getRoot());
        try {
            BundleContext otherContext = other.getBundleContext();
            Manifest foreignManifest = manifest("foreign");
            InputStream foreignJar = jar(foreignManifest);
            Bundle foreign = otherContext.installBundle("test:foreign", foreignJar);

            assertBundleRejected(foreign);
            assertBundleRejected(otherContext.getBundle());
            assertBundleRejected(other);
        } finally {
            other.stop();
            other.waitForStop(0);
        }
    }

    private void assertBundleRejected(Bundle bundle) {
        try {
            startLevel.setBundleStartLevel(bundle, BUNDLE_LEVEL);
            fail("setBundleStartLevel must reject the bundle");
        } catch (IllegalArgumentException expected) {
            assertNotNull(expected);
        }

        try {
            startLevel.getBundleStartLevel(bundle);
            fail("getBundleStartLevel must reject the bundle");
        } catch (IllegalArgumentException expected) {
            assertNotNull(expected);
        }
    }

    @Test(timeout = 60000)
    public void setStartLevelBelowOneThrowsIllegalArgumentException() throws Exception {
        int activeLevel = startLevel.getStartLevel();
        Bundle bundle = installPlain();
        bundle.start();
        assertEquals(Bundle.ACTIVE, bundle.getState());

        for (int level : new int[] {0, -1}) {
            try {
                startLevel.setStartLevel(level);
                fail("Expected IllegalArgumentException for start level " + level);
            } catch (IllegalArgumentException expected) {
                assertEquals(activeLevel, startLevel.getStartLevel());
            }
        }

        setStartLevelAndWait(activeLevel);
        assertEquals(activeLevel, startLevel.getStartLevel());
        assertEquals(Bundle.ACTIVE, bundle.getState());
    }

    @Test(timeout = 60000)
    public void setBundleStartLevelBelowOneThrowsIllegalArgumentException() throws Exception {
        Bundle bundle = installPlain();
        int before = startLevel.getBundleStartLevel(bundle);

        for (int level : new int[] {0, -1}) {
            try {
                startLevel.setBundleStartLevel(bundle, level);
                fail("Expected IllegalArgumentException for start level " + level);
            } catch (IllegalArgumentException expected) {
                assertEquals(before, startLevel.getBundleStartLevel(bundle));
            }
        }
    }

    @Test(timeout = 60000)
    public void setInitialBundleStartLevelBelowOneThrowsIllegalArgumentException() {
        int before = startLevel.getInitialBundleStartLevel();

        for (int level : new int[] {0, -1}) {
            try {
                startLevel.setInitialBundleStartLevel(level);
                fail("Expected IllegalArgumentException for start level " + level);
            } catch (IllegalArgumentException expected) {
                assertEquals(before, startLevel.getInitialBundleStartLevel());
            }
        }
    }

    @Test(timeout = 60000)
    public void frameworkStopStopsBundlesWhileStopping() throws Exception {
        String symbolicName = "recording";
        String stopped = RecordingActivator.STOPPED + symbolicName;
        System.clearProperty(stopped);
        Manifest manifest = manifest(symbolicName);
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue(Constants.BUNDLE_ACTIVATOR, RecordingActivator.class.getName());
        attributes.putValue(Constants.IMPORT_PACKAGE, "org.osgi.framework");
        InputStream bundleJar = jar(manifest, RecordingActivator.class);
        Bundle bundle = context.installBundle("test:" + symbolicName, bundleJar);
        bundle.start();
        assertEquals(Bundle.ACTIVE, bundle.getState());

        framework.stop();
        framework.waitForStop(10000);

        long deadline = System.currentTimeMillis() + 10000;
        while (System.getProperty(stopped) == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        assertEquals(Integer.toString(Bundle.STOPPING), System.getProperty(stopped));
    }

    private Bundle install(String symbolicName, boolean lazy) throws Exception {
        Manifest manifest = manifest(symbolicName);
        if (lazy) {
            manifest.getMainAttributes().putValue("Bundle-ActivationPolicy", "lazy");
        }
        InputStream bundleJar = jar(manifest, Marker.class);
        Bundle bundle = context.installBundle("test:" + symbolicName, bundleJar);
        startLevel.setBundleStartLevel(bundle, BUNDLE_LEVEL);

        return bundle;
    }

    private Bundle installPlain() throws Exception {
        Manifest manifest = manifest("plain");
        InputStream bundleJar = jar(manifest);

        return context.installBundle("test:plain", bundleJar);
    }

    private void setBundleStartLevelAndWait(Bundle bundle, int level, int eventType)
            throws InterruptedException {
        CountDownLatch fired = new CountDownLatch(1);
        BundleListener listener =
                event -> {
                    if (event.getBundle() == bundle && event.getType() == eventType) {
                        fired.countDown();
                    }
                };
        context.addBundleListener(listener);
        try {
            startLevel.setBundleStartLevel(bundle, level);

            assertTrue(fired.await(30, TimeUnit.SECONDS));
        } finally {
            context.removeBundleListener(listener);
        }
    }

    private void setStartLevelAndWait(int level) throws InterruptedException {
        CountDownLatch changed = new CountDownLatch(1);
        FrameworkListener listener =
                event -> {
                    if (event.getType() == FrameworkEvent.STARTLEVEL_CHANGED) {
                        changed.countDown();
                    }
                };
        context.addFrameworkListener(listener);
        try {
            startLevel.setStartLevel(level);

            assertTrue(changed.await(30, TimeUnit.SECONDS));
        } finally {
            context.removeFrameworkListener(listener);
        }
    }
}
