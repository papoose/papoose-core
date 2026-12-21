// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.newFramework;
import static org.papoose.framework.launch.TestBundles.servicesConfiguration;
import static org.papoose.framework.launch.TestBundles.stopAndWait;

import com.acme.fixture.Marker;
import com.acme.fixture.activator.ClassLoadingStopActivator;
import com.acme.fixture.activator.RecordingActivator;
import com.acme.fixture.activator.SystemStoppingActivator;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.startlevel.StartLevel;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/** Tests how the framework starts and stops bundles by their autostart setting. */
public class FrameworkAutostartTest {
    private static final String LAZY = "autostart.lazy";
    private static final String EAGER = "autostart.eager";
    private static final String OTHER = "autostart.other";
    private static final String LOADER = "autostart.loader";
    private static final String STOPPER = "autostart.stopper";

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private final List<Framework> frameworks = new ArrayList<>();

    @Before
    public void clearProperties() {
        for (String name : new String[] {LAZY, EAGER, OTHER, LOADER}) {
            System.clearProperty(RecordingActivator.STARTED + name);
            System.clearProperty(RecordingActivator.STOPPED + name);
        }
        System.clearProperty(ClassLoadingStopActivator.DONE);
    }

    @After
    public void tearDown() throws Exception {
        for (Framework framework : frameworks) {
            stopAndWait(framework);
        }
    }

    @Test(timeout = 60000)
    public void startedBundleIsActiveAfterNewLaunch() throws Exception {
        File root = storage.getRoot();
        Framework first = launch(root, Collections.emptyMap());
        Bundle started = install(first, EAGER, false);
        install(first, OTHER, false);
        started.start();
        stopAndWait(first);

        Framework second = launch(root, Collections.emptyMap());

        assertEquals(Bundle.ACTIVE, find(second, EAGER).getState());
        assertNotEquals(Bundle.ACTIVE, find(second, OTHER).getState());
    }

    @Test(timeout = 60000)
    public void lazyBundleWaitsForActivationAfterNewLaunch() throws Exception {
        File root = storage.getRoot();
        Framework first = launch(root, Collections.emptyMap());
        install(first, LAZY, true).start(Bundle.START_ACTIVATION_POLICY);
        install(first, EAGER, true).start();
        stopAndWait(first);
        System.clearProperty(RecordingActivator.STARTED + EAGER);

        Framework second = launch(root, Collections.emptyMap());

        assertEquals(Bundle.STARTING, find(second, LAZY).getState());
        assertNull(System.getProperty(RecordingActivator.STARTED + LAZY));
        assertEquals(Bundle.ACTIVE, find(second, EAGER).getState());
        assertNotNull(System.getProperty(RecordingActivator.STARTED + EAGER));
    }

    @Test(timeout = 60000)
    public void lazyBundleIsNotActivatedDuringShutdown() throws Exception {
        Map<String, String> configuration = servicesConfiguration();
        configuration.put(ClassLoadingStopActivator.BUNDLE, LAZY);
        configuration.put(ClassLoadingStopActivator.CLASS, Marker.class.getName());
        Framework framework = launch(storage.getRoot(), configuration);
        Bundle lazy = install(framework, LAZY, true);
        lazy.start(Bundle.START_ACTIVATION_POLICY);
        Bundle loader =
                installWithActivator(framework, LOADER, ClassLoadingStopActivator.class, false);
        loader.start();
        BundleEvents events = BundleEvents.record(framework.getBundleContext(), lazy);

        stopAndWait(framework);

        long deadline = System.currentTimeMillis() + 10000;
        while (System.getProperty(ClassLoadingStopActivator.DONE) == null
                && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        assertEquals(Marker.class.getName(), System.getProperty(ClassLoadingStopActivator.DONE));
        assertNull(System.getProperty(RecordingActivator.STARTED + LAZY));
        assertFalse(events.get().contains("STARTED"));
    }

    @Test(timeout = 60000)
    public void startedBundleIsActiveWhenStartReturnsWithStartLevelService() throws Exception {
        File root = storage.getRoot();
        Framework first = launch(root, servicesConfiguration());
        install(first, EAGER, false).start();
        stopAndWait(first);

        Framework second = newFramework(root, servicesConfiguration());
        frameworks.add(second);
        second.init();
        second.start();

        assertEquals(Bundle.ACTIVE, find(second, EAGER).getState());
        BundleContext context = second.getBundleContext();
        ServiceReference reference = context.getServiceReference(StartLevel.class.getName());
        StartLevel startLevel = (StartLevel) context.getService(reference);
        assertEquals(1, startLevel.getStartLevel());
    }

    @Test(timeout = 60000)
    public void stopStopsActiveBundlesAndKeepsAutostart() throws Exception {
        File root = storage.getRoot();
        Framework first = launch(root, Collections.emptyMap());
        install(first, EAGER, false).start();

        stopAndWait(first);

        assertEquals(
                Integer.toString(Bundle.STOPPING),
                System.getProperty(RecordingActivator.STOPPED + EAGER));

        System.clearProperty(RecordingActivator.STARTED + EAGER);
        Framework second = launch(root, Collections.emptyMap());

        assertEquals(Bundle.ACTIVE, find(second, EAGER).getState());
        assertTrue(Boolean.getBoolean(RecordingActivator.STARTED + EAGER));
    }

    @Test(timeout = 60000)
    public void startIsStartingWhileBundlesStart() throws Exception {
        File root = storage.getRoot();
        Framework first = launch(root, Collections.emptyMap());
        installWithActivator(first, STOPPER, SystemStoppingActivator.class, false).start();
        stopAndWait(first);
        Framework second =
                newFramework(root, Collections.singletonMap(SystemStoppingActivator.STOP, "true"));
        frameworks.add(second);

        for (int i = 0; i < 2; i++) {
            System.clearProperty(SystemStoppingActivator.STATE);

            second.start();

            assertEquals(
                    Integer.toString(Bundle.STARTING),
                    System.getProperty(SystemStoppingActivator.STATE));
            FrameworkEvent event = second.waitForStop(10000);
            assertEquals(FrameworkEvent.STOPPED, event.getType());
            assertEquals(Bundle.RESOLVED, second.getState());
        }
    }

    @Test(timeout = 60000)
    public void updateIsStartingWhileBundlesStart() throws Exception {
        Framework framework = launch(storage.getRoot(), Collections.emptyMap());
        installWithActivator(framework, STOPPER, SystemStoppingActivator.class, false).start();
        System.clearProperty(SystemStoppingActivator.STATE);

        framework.update();

        long deadline = System.currentTimeMillis() + 10000;
        while (System.getProperty(SystemStoppingActivator.STATE) == null
                && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        assertEquals(
                Integer.toString(Bundle.STARTING),
                System.getProperty(SystemStoppingActivator.STATE));
    }

    private Framework launch(File root, Map<String, String> configuration) throws Exception {
        Framework framework = newFramework(root, configuration);
        frameworks.add(framework);
        framework.init();
        framework.start();

        return framework;
    }

    private static Bundle install(Framework framework, String symbolicName, boolean lazy)
            throws Exception {
        return installWithActivator(framework, symbolicName, RecordingActivator.class, lazy);
    }

    private static Bundle installWithActivator(
            Framework framework, String symbolicName, Class<?> activator, boolean lazy)
            throws Exception {
        Manifest manifest = manifest(symbolicName);
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue(Constants.BUNDLE_ACTIVATOR, activator.getName());
        attributes.putValue(Constants.IMPORT_PACKAGE, "org.osgi.framework");
        if (lazy) {
            attributes.putValue(Constants.BUNDLE_ACTIVATIONPOLICY, "lazy");
        }
        InputStream bundleJar = jar(manifest, activator, Marker.class);
        BundleContext context = framework.getBundleContext();

        return context.installBundle("test:" + symbolicName, bundleJar);
    }

    private static Bundle find(Framework framework, String symbolicName) {
        for (Bundle bundle : framework.getBundleContext().getBundles()) {
            if (symbolicName.equals(bundle.getSymbolicName())) {
                return bundle;
            }
        }

        throw new AssertionError("No bundle " + symbolicName);
    }
}
