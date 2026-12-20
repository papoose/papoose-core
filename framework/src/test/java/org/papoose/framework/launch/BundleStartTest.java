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

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.startlevel.StartLevel;

import java.io.InputStream;
import java.util.Arrays;
import java.util.jar.Manifest;

/** Tests the start options and the lazy activation of bundles. */
public class BundleStartTest {
    @Rule public final TemporaryFolder storage = new TemporaryFolder();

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
    public void startWithoutPolicyOptionActivatesLazyBundle() throws Exception {
        Bundle bundle = installLazy("lazy");
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.start();

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertEquals(Arrays.asList("STARTING", "STARTED"), events.get());
    }

    @Test(timeout = 60000)
    public void startWithPolicyOptionRecordsDeclaredActivationForEagerBundle() throws Exception {
        Manifest manifest = manifest("eager");
        InputStream bundleJar = jar(manifest);
        Bundle bundle = context.installBundle("test:eager", bundleJar);

        bundle.start(Bundle.START_ACTIVATION_POLICY);

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertTrue(startLevel.isBundleActivationPolicyUsed(bundle));
    }

    @Test(timeout = 60000)
    public void transientStartWithPolicyOptionDoesNotChangeAutostart() throws Exception {
        Bundle bundle = installLazy("lazy");

        bundle.start(Bundle.START_TRANSIENT | Bundle.START_ACTIVATION_POLICY);

        assertEquals(Bundle.STARTING, bundle.getState());
        assertFalse(startLevel.isBundlePersistentlyStarted(bundle));
    }

    @Test(timeout = 60000)
    public void transientStartOfLazyBundleActivatesEagerly() throws Exception {
        Bundle bundle = installLazy("lazy");

        bundle.start(Bundle.START_TRANSIENT);

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertFalse(startLevel.isBundlePersistentlyStarted(bundle));
    }

    @Test(timeout = 60000)
    public void stopOfBundleThatWaitsForLazyActivationFiresStoppingAndStopped() throws Exception {
        Bundle bundle = installLazy("lazy");
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        assertEquals(Bundle.STARTING, bundle.getState());
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.stop();

        assertEquals(Bundle.RESOLVED, bundle.getState());
        assertEquals(Arrays.asList("STOPPING", "STOPPED"), events.get());
    }

    @Test(timeout = 60000)
    public void classLoadActivatesBundleThatWaitsForLazyActivation() throws Exception {
        Bundle bundle = installLazy("lazy");
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.loadClass(Marker.class.getName());

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertEquals(Arrays.asList("STARTING", "STARTED"), events.get());
    }

    @Test(timeout = 60000)
    public void loadOfLoadedClassActivatesBundleAfterSecondLazyStart() throws Exception {
        Bundle bundle = installLazy("lazy");
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        bundle.stop();
        bundle.loadClass(Marker.class.getName());
        assertEquals(Bundle.RESOLVED, bundle.getState());
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.start(Bundle.START_ACTIVATION_POLICY);
        bundle.loadClass(Marker.class.getName());

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertEquals(Arrays.asList("LAZY_ACTIVATION", "STARTING", "STARTED"), events.get());
    }

    @Test(timeout = 60000)
    public void startOfActiveBundleKeepsAutostartSetting() throws Exception {
        Manifest manifest = manifest("eager");
        InputStream bundleJar = jar(manifest);
        Bundle bundle = context.installBundle("test:eager", bundleJar);
        bundle.start(Bundle.START_TRANSIENT);

        bundle.start();

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertFalse(startLevel.isBundlePersistentlyStarted(bundle));
    }

    @Test(timeout = 60000)
    public void startOfFragmentThrowsBundleException() throws Exception {
        Bundle fragment = installFragment();

        try {
            fragment.start();
            fail("The start of a fragment bundle must throw a BundleException");
        } catch (BundleException expected) {
            assertNotEquals(Bundle.ACTIVE, fragment.getState());
        }
    }

    @Test(timeout = 60000)
    public void stopOfFragmentThrowsBundleException() throws Exception {
        Bundle fragment = installFragment();

        try {
            fragment.stop();
            fail("The stop of a fragment bundle must throw a BundleException");
        } catch (BundleException expected) {
            assertNotEquals(Bundle.UNINSTALLED, fragment.getState());
        }
    }

    private Bundle installFragment() throws Exception {
        Manifest hostManifest = manifest("host");
        InputStream hostJar = jar(hostManifest);
        context.installBundle("test:host", hostJar);

        Manifest manifest = manifest("fragment");
        manifest.getMainAttributes().putValue("Fragment-Host", "host");
        InputStream fragmentJar = jar(manifest);

        return context.installBundle("test:fragment", fragmentJar);
    }

    private Bundle installLazy(String symbolicName) throws Exception {
        Manifest manifest = manifest(symbolicName);
        manifest.getMainAttributes().putValue("Bundle-ActivationPolicy", "lazy");
        InputStream bundleJar = jar(manifest, Marker.class);

        return context.installBundle("test:" + symbolicName, bundleJar);
    }
}
