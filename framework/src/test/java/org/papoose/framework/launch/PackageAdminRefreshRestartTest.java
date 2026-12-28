// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.SynchronousBundleListener;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;
import org.osgi.service.startlevel.StartLevel;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.jar.Manifest;

/** Tests the stop and the restart of bundles in a package refresh. */
public class PackageAdminRefreshRestartTest {
    private static final String SHARED_PACKAGE = "com.acme.shared";

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Framework framework;
    private BundleContext context;
    private PackageAdmin packageAdmin;
    private StartLevel startLevel;

    @Before
    public void setUp() throws Exception {
        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();
        ServiceReference packageAdminReference =
                context.getServiceReference(PackageAdmin.class.getName());
        packageAdmin = (PackageAdmin) context.getService(packageAdminReference);
        ServiceReference startLevelReference =
                context.getServiceReference(StartLevel.class.getName());
        startLevel = (StartLevel) context.getService(startLevelReference);
    }

    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 60000)
    public void refreshKeepsTransientlyStartedBundleNotPersistent() throws Exception {
        Bundle exporter = install("exporter", "Export-Package", SHARED_PACKAGE);
        Bundle importer = install("importer", "Import-Package", SHARED_PACKAGE);
        exporter.start();
        importer.start(Bundle.START_TRANSIENT);
        List<String> events = recordBundleEvents();

        refreshAndWait(exporter);

        assertTrue(events.contains("STARTED importer"));
        assertEquals(Bundle.ACTIVE, importer.getState());
        assertFalse(startLevel.isBundlePersistentlyStarted(importer));
    }

    @Test(timeout = 60000)
    public void refreshKeepsPersistentlyStartedBundlePersistent() throws Exception {
        Bundle exporter = install("exporter", "Export-Package", SHARED_PACKAGE);
        Bundle importer = install("importer", "Import-Package", SHARED_PACKAGE);
        exporter.start();
        importer.start();
        List<String> events = recordBundleEvents();

        refreshAndWait(exporter);

        assertTrue(events.contains("STARTED importer"));
        assertEquals(Bundle.ACTIVE, importer.getState());
        assertTrue(startLevel.isBundlePersistentlyStarted(importer));
    }

    @Test(timeout = 60000)
    public void refreshStopsAllBundlesBeforeItStartsOneInStartLevelOrder() throws Exception {
        List<String> events = refreshStartLevelFixture();

        List<String> expected =
                Arrays.asList(
                        "STOPPED a",
                        "STOPPED b",
                        "STOPPED x",
                        "STARTED x",
                        "STARTED b",
                        "STARTED a");
        assertEquals(expected, stopAndStartEvents(events));
    }

    @Test(timeout = 60000)
    public void refreshStopsHigherStartLevelBundlesFirst() throws Exception {
        List<String> events = refreshStartLevelFixture();

        List<String> stopped = new ArrayList<>();
        for (String event : stopAndStartEvents(events)) {
            if (event.startsWith("STOPPED")) {
                stopped.add(event);
            }
        }
        assertEquals(Arrays.asList("STOPPED a", "STOPPED b", "STOPPED x"), stopped);
    }

    @Test(timeout = 60000)
    public void refreshStartsLowerStartLevelBundlesFirst() throws Exception {
        List<String> events = refreshStartLevelFixture();

        List<String> started = new ArrayList<>();
        for (String event : stopAndStartEvents(events)) {
            if (event.startsWith("STARTED")) {
                started.add(event);
            }
        }
        assertEquals(Arrays.asList("STARTED x", "STARTED b", "STARTED a"), started);
    }

    @Test(timeout = 60000)
    public void refreshKeepsActivationPolicyOfLazyStartingBundle() throws Exception {
        Bundle lazy = installLazy();
        List<String> events = recordBundleEvents();
        lazy.start(Bundle.START_ACTIVATION_POLICY);
        assertEquals(Bundle.STARTING, lazy.getState());

        refreshAndWait(lazy);

        assertEquals(Bundle.STARTING, lazy.getState());
        assertEquals(2, Collections.frequency(events, "LAZY_ACTIVATION lazy"));
        assertTrue(startLevel.isBundleActivationPolicyUsed(lazy));
    }

    @Test(timeout = 60000)
    public void refreshDoesNotActivateLazyStartingBundle() throws Exception {
        Bundle lazy = installLazy();
        List<String> events = recordBundleEvents();
        lazy.start(Bundle.START_ACTIVATION_POLICY);

        refreshAndWait(lazy);

        assertEquals(2, Collections.frequency(events, "RESOLVED lazy"));
        assertFalse(events.contains("STARTING lazy"));
        assertFalse(events.contains("STARTED lazy"));
        assertEquals(Bundle.STARTING, lazy.getState());
    }

    @Test(timeout = 60000)
    public void refreshCompletesWhenABundleIsUninstalledBeforeItsStartLevelIsRead()
            throws Exception {
        Bundle exporter = install("exporter", "Export-Package", SHARED_PACKAGE);
        Bundle removed = install("removed", "Import-Package", SHARED_PACKAGE);
        Bundle importer = install("importer", "Import-Package", SHARED_PACKAGE);
        exporter.start();
        removed.start();
        importer.start();
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put(Constants.SERVICE_RANKING, 1);
        UninstallingFactory factory = new UninstallingFactory(removed, startLevel);
        context.registerService(StartLevel.class.getName(), factory, properties);

        refreshAndWait(exporter);

        assertEquals(Bundle.UNINSTALLED, removed.getState());
        assertEquals(Bundle.ACTIVE, exporter.getState());
        assertEquals(Bundle.ACTIVE, importer.getState());
    }

    private List<String> refreshStartLevelFixture() throws Exception {
        CountDownLatch changed = new CountDownLatch(1);
        context.addFrameworkListener(
                event -> {
                    if (event.getType() == FrameworkEvent.STARTLEVEL_CHANGED
                            && startLevel.getStartLevel() == 3) {
                        changed.countDown();
                    }
                });
        startLevel.setStartLevel(3);
        assertTrue(changed.await(30, TimeUnit.SECONDS));

        Bundle a = install("a", "Import-Package", SHARED_PACKAGE);
        Bundle b = install("b", "Import-Package", SHARED_PACKAGE);
        Bundle x = install("x", "Export-Package", SHARED_PACKAGE);
        startLevel.setBundleStartLevel(a, 3);
        startLevel.setBundleStartLevel(b, 2);
        x.start();
        b.start();
        a.start();
        List<String> events = recordBundleEvents();

        refreshAndWait(x);

        return events;
    }

    private static List<String> stopAndStartEvents(List<String> events) {
        List<String> result = new ArrayList<>();
        synchronized (events) {
            for (String event : events) {
                if (event.startsWith("STOPPED") || event.startsWith("STARTED")) {
                    result.add(event);
                }
            }
        }

        return result;
    }

    private Bundle installLazy() throws Exception {
        return install("lazy", "Bundle-ActivationPolicy", "lazy");
    }

    private Bundle install(String symbolicName, String header, String value) throws Exception {
        Manifest manifest = manifest(symbolicName);
        manifest.getMainAttributes().putValue(header, value);
        InputStream bundleJar = jar(manifest);

        return context.installBundle("test:" + symbolicName, bundleJar);
    }

    private List<String> recordBundleEvents() {
        List<String> events = Collections.synchronizedList(new ArrayList<>());
        context.addBundleListener(
                (SynchronousBundleListener)
                        event -> {
                            String name = event.getBundle().getSymbolicName();
                            events.add(typeName(event.getType()) + " " + name);
                        });

        return events;
    }

    private static String typeName(int type) {
        switch (type) {
            case BundleEvent.STOPPED:
                return "STOPPED";
            case BundleEvent.STARTED:
                return "STARTED";
            case BundleEvent.STARTING:
                return "STARTING";
            case BundleEvent.RESOLVED:
                return "RESOLVED";
            case BundleEvent.LAZY_ACTIVATION:
                return "LAZY_ACTIVATION";
            default:
                return "OTHER";
        }
    }

    private void refreshAndWait(Bundle bundle) throws InterruptedException {
        CountDownLatch refreshed = new CountDownLatch(1);
        context.addFrameworkListener(
                event -> {
                    if (event.getType() == FrameworkEvent.PACKAGES_REFRESHED) {
                        refreshed.countDown();
                    }
                });

        packageAdmin.refreshPackages(new Bundle[] {bundle});

        assertTrue(refreshed.await(30, TimeUnit.SECONDS));
    }

    /** Uninstalls a bundle. Then the factory supplies the Start Level service. */
    private static class UninstallingFactory implements ServiceFactory {
        private final Bundle bundle;
        private final StartLevel startLevel;

        UninstallingFactory(Bundle bundle, StartLevel startLevel) {
            this.bundle = bundle;
            this.startLevel = startLevel;
        }

        @Override
        public Object getService(Bundle user, ServiceRegistration registration) {
            try {
                bundle.uninstall();
            } catch (BundleException e) {
                throw new IllegalStateException(e);
            }

            return startLevel;
        }

        @Override
        public void ungetService(Bundle user, ServiceRegistration registration, Object service) {}
    }
}
