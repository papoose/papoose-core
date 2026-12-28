// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.BundleException;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.SynchronousBundleListener;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;
import org.papoose.core.PapooseConstants;
import org.papoose.core.PapooseFrameworkFactory;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.jar.Manifest;

/** Tests the package admin service of a framework instance. */
public class PackageAdminRefreshTest {
    private static final String SHARED_PACKAGE = "com.acme.shared";

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    @Test(timeout = 60000)
    public void testRefreshPackagesWithNullRefreshesAllBundles() throws Exception {
        Map<String, String> configuration = new HashMap<>();
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_STORE_TYPE, "MEMORY");
        configuration.put(PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES, "package-admin");
        configuration.put("package-admin", "org.papoose.core.PackageAdminImpl");

        Framework framework = new PapooseFrameworkFactory().newFramework(configuration);
        framework.init();
        framework.start();

        try {
            BundleContext context = framework.getBundleContext();
            ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());
            assertNotNull(reference);

            PackageAdmin packageAdmin = (PackageAdmin) context.getService(reference);
            CountDownLatch refreshed = new CountDownLatch(1);
            context.addFrameworkListener(
                    event -> {
                        if (event.getType() == FrameworkEvent.PACKAGES_REFRESHED) {
                            refreshed.countDown();
                        }
                    });

            packageAdmin.refreshPackages(null);

            assertTrue(refreshed.await(30, TimeUnit.SECONDS));
        } finally {
            framework.stop();
            framework.waitForStop(0);
        }
    }

    @Test(timeout = 60000)
    public void refreshRemovesExportsOfUninstalledBundle() throws Exception {
        Framework framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        try {
            BundleContext context = framework.getBundleContext();
            PackageAdmin packageAdmin = packageAdmin(context);
            Bundle exporter = install(context, "exporter", "Export-Package", SHARED_PACKAGE);
            Bundle importer = install(context, "importer", "Import-Package", SHARED_PACKAGE);
            exporter.start();
            importer.start();
            exporter.uninstall();
            assertNotNull(packageAdmin.getExportedPackage(SHARED_PACKAGE));

            refreshAndWait(context, packageAdmin, new Bundle[] {exporter});

            assertNull(packageAdmin.getExportedPackage(SHARED_PACKAGE));
            assertNull(packageAdmin.getExportedPackages(exporter));
            assertEquals(Bundle.INSTALLED, importer.getState());
        } finally {
            stop(framework);
        }
    }

    @Test(timeout = 60000)
    public void refreshWithNullRemovesUninstalledExporter() throws Exception {
        Framework framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        try {
            BundleContext context = framework.getBundleContext();
            PackageAdmin packageAdmin = packageAdmin(context);
            Bundle exporter = install(context, "exporter", "Export-Package", SHARED_PACKAGE);
            Bundle importer = install(context, "importer", "Import-Package", SHARED_PACKAGE);
            exporter.start();
            importer.start();
            exporter.uninstall();
            importer.uninstall();

            refreshAndWait(context, packageAdmin, null);

            Bundle late = install(context, "late.importer", "Import-Package", SHARED_PACKAGE);
            try {
                late.start();
                fail("The bundle must not resolve against an uninstalled exporter");
            } catch (BundleException expected) {
                assertEquals(Bundle.INSTALLED, late.getState());
            }
        } finally {
            stop(framework);
        }
    }

    @Test(timeout = 60000)
    public void refreshUnresolvesTransitiveDependentsOnly() throws Exception {
        Framework framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        try {
            BundleContext context = framework.getBundleContext();
            PackageAdmin packageAdmin = packageAdmin(context);
            Bundle exporter = install(context, "exporter", "Export-Package", "com.acme.p1");
            Manifest middleManifest = manifest("middle");
            middleManifest.getMainAttributes().putValue("Import-Package", "com.acme.p1");
            middleManifest.getMainAttributes().putValue("Export-Package", "com.acme.p2");
            InputStream middleJar = jar(middleManifest);
            Bundle middle = context.installBundle("test:middle", middleJar);
            Bundle last = install(context, "last", "Import-Package", "com.acme.p2");
            Bundle unrelated = install(context, "unrelated", "Export-Package", "com.acme.p3");
            exporter.start();
            middle.start();
            last.start();
            unrelated.start();
            List<String> events = recordBundleEvents(context);
            exporter.uninstall();

            refreshAndWait(context, packageAdmin, new Bundle[] {exporter});

            assertEquals(Bundle.INSTALLED, middle.getState());
            assertEquals(Bundle.INSTALLED, last.getState());
            assertEquals(Bundle.ACTIVE, unrelated.getState());
            assertFalse(events.contains("STOPPED unrelated"));
        } finally {
            stop(framework);
        }
    }

    @Test(timeout = 60000)
    public void packagesRefreshedEventFollowsRestartOfBundles() throws Exception {
        Framework framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        try {
            BundleContext context = framework.getBundleContext();
            PackageAdmin packageAdmin = packageAdmin(context);
            Bundle exporter = install(context, "exporter", "Export-Package", SHARED_PACKAGE);
            Bundle importer = install(context, "importer", "Import-Package", SHARED_PACKAGE);
            exporter.start();
            importer.start();
            List<String> events = recordBundleEvents(context);
            CountDownLatch refreshed = new CountDownLatch(1);
            context.addFrameworkListener(
                    event -> {
                        if (event.getType() == FrameworkEvent.PACKAGES_REFRESHED) {
                            events.add("PACKAGES_REFRESHED");
                            refreshed.countDown();
                        }
                    });

            packageAdmin.refreshPackages(new Bundle[] {exporter});

            assertTrue(refreshed.await(30, TimeUnit.SECONDS));
            int refreshedIndex = events.indexOf("PACKAGES_REFRESHED");
            int exporterStarted = events.indexOf("STARTED exporter");
            int importerStarted = events.indexOf("STARTED importer");
            assertTrue(exporterStarted >= 0);
            assertTrue(importerStarted >= 0);
            assertTrue(exporterStarted < refreshedIndex);
            assertTrue(importerStarted < refreshedIndex);
        } finally {
            stop(framework);
        }
    }

    @Test(timeout = 60000)
    public void refreshStopsAndRestartsActiveImporter() throws Exception {
        Framework framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        try {
            BundleContext context = framework.getBundleContext();
            PackageAdmin packageAdmin = packageAdmin(context);
            String markerPackage = Marker.class.getPackage().getName();
            Manifest exporterManifest = manifest("exporter");
            exporterManifest.getMainAttributes().putValue("Export-Package", markerPackage);
            InputStream exporterJar = jar(exporterManifest, Marker.class);
            Bundle exporter = context.installBundle("test:exporter", exporterJar);
            Bundle importer = install(context, "importer", "Import-Package", markerPackage);
            exporter.start();
            importer.start();
            Class<?> before = importer.loadClass(Marker.class.getName());
            List<String> events = recordBundleEvents(context);

            refreshAndWait(context, packageAdmin, new Bundle[] {exporter});

            int stopped = events.indexOf("STOPPED importer");
            int started = events.indexOf("STARTED importer");
            assertTrue(stopped >= 0);
            assertTrue(stopped < started);
            assertEquals(Bundle.ACTIVE, importer.getState());
            Class<?> after = importer.loadClass(Marker.class.getName());
            assertNotSame(before, after);
        } finally {
            stop(framework);
        }
    }

    @Test(timeout = 60000)
    public void refreshReportsFailedRestartAsErrorEventOfThatBundle() throws Exception {
        Framework framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        try {
            BundleContext context = framework.getBundleContext();
            PackageAdmin packageAdmin = packageAdmin(context);
            Bundle exporter = install(context, "exporter", "Export-Package", SHARED_PACKAGE);
            Bundle importer = install(context, "importer", "Import-Package", SHARED_PACKAGE);
            exporter.start();
            importer.start();
            List<FrameworkEvent> errors = Collections.synchronizedList(new ArrayList<>());
            CountDownLatch refreshed = new CountDownLatch(1);
            context.addFrameworkListener(
                    event -> {
                        if (event.getType() == FrameworkEvent.ERROR) {
                            errors.add(event);
                        } else if (event.getType() == FrameworkEvent.PACKAGES_REFRESHED) {
                            refreshed.countDown();
                        }
                    });
            exporter.uninstall();

            packageAdmin.refreshPackages(new Bundle[] {exporter});

            assertTrue(refreshed.await(30, TimeUnit.SECONDS));
            boolean found = false;
            synchronized (errors) {
                for (FrameworkEvent error : errors) {
                    if (error.getBundle() == importer
                            && error.getThrowable() instanceof BundleException) {
                        found = true;
                    }
                }
            }
            assertTrue(found);
        } finally {
            stop(framework);
        }
    }

    @Test(timeout = 60000)
    public void refreshFiresUnresolvedForEachBundleOfGraph() throws Exception {
        Framework framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        try {
            BundleContext context = framework.getBundleContext();
            PackageAdmin packageAdmin = packageAdmin(context);
            Bundle exporter = install(context, "exporter", "Export-Package", SHARED_PACKAGE);
            Bundle importer = install(context, "importer", "Import-Package", SHARED_PACKAGE);
            exporter.start();
            importer.start();
            BundleEventLog log = BundleEventLog.record(context);

            refreshAndWait(context, packageAdmin, new Bundle[] {exporter});

            List<String> events = log.get();
            assertEquals(
                    events.toString(), 1, Collections.frequency(events, "UNRESOLVED exporter"));
            assertEquals(
                    events.toString(), 1, Collections.frequency(events, "UNRESOLVED importer"));
        } finally {
            stop(framework);
        }
    }

    @Test(timeout = 60000)
    public void refreshFiresUnresolvedAfterStopsAndBeforeStarts() throws Exception {
        Framework framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        try {
            BundleContext context = framework.getBundleContext();
            PackageAdmin packageAdmin = packageAdmin(context);
            Bundle exporter = install(context, "exporter", "Export-Package", SHARED_PACKAGE);
            Bundle importer = install(context, "importer", "Import-Package", SHARED_PACKAGE);
            exporter.start();
            importer.start();
            BundleEventLog log = BundleEventLog.record(context);

            refreshAndWait(context, packageAdmin, new Bundle[] {exporter});

            List<String> events = log.get();
            int firstUnresolved =
                    Math.min(
                            events.indexOf("UNRESOLVED exporter"),
                            events.indexOf("UNRESOLVED importer"));
            int lastUnresolved =
                    Math.max(
                            events.indexOf("UNRESOLVED exporter"),
                            events.indexOf("UNRESOLVED importer"));
            int firstStarting =
                    Math.min(
                            events.indexOf("STARTING exporter"),
                            events.indexOf("STARTING importer"));
            int stoppedExporter = events.indexOf("STOPPED exporter");
            int stoppedImporter = events.indexOf("STOPPED importer");
            assertTrue(events.toString(), stoppedExporter >= 0 && stoppedImporter >= 0);
            assertTrue(events.toString(), firstUnresolved >= 0);
            assertTrue(events.toString(), stoppedExporter < firstUnresolved);
            assertTrue(events.toString(), stoppedImporter < firstUnresolved);
            assertTrue(events.toString(), firstStarting >= 0);
            assertTrue(events.toString(), lastUnresolved < firstStarting);
        } finally {
            stop(framework);
        }
    }

    @Test(timeout = 60000)
    public void refreshRejectsBundlesOfADifferentFramework() throws Exception {
        Framework framework = TestBundles.startFrameworkWithServices(storage.newFolder());
        try {
            Framework other = TestBundles.startFrameworkWithServices(storage.newFolder());
            try {
                BundleContext context = framework.getBundleContext();
                PackageAdmin packageAdmin = packageAdmin(context);
                Bundle own = install(context, "own", "Export-Package", SHARED_PACKAGE);
                BundleContext otherContext = other.getBundleContext();
                Bundle foreign = install(otherContext, "foreign", "Export-Package", SHARED_PACKAGE);

                assertRejected(packageAdmin, foreign);
                assertRejected(packageAdmin, own, foreign);
                assertRejected(packageAdmin, otherContext.getBundle());
                assertRejected(packageAdmin, other);
            } finally {
                stop(other);
            }
        } finally {
            stop(framework);
        }
    }

    @Test(timeout = 60000)
    public void refreshAcceptsTheSystemBundle() throws Exception {
        Framework framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        try {
            BundleContext context = framework.getBundleContext();
            PackageAdmin packageAdmin = packageAdmin(context);

            refreshAndWait(context, packageAdmin, new Bundle[] {context.getBundle()});
            refreshAndWait(context, packageAdmin, new Bundle[] {framework});

            assertEquals(Bundle.ACTIVE, framework.getState());
        } finally {
            stop(framework);
        }
    }

    private static void assertRejected(PackageAdmin packageAdmin, Bundle... bundles) {
        try {
            packageAdmin.refreshPackages(bundles);
        } catch (IllegalArgumentException expected) {
            return;
        }

        fail("The bundles must be rejected");
    }

    private static PackageAdmin packageAdmin(BundleContext context) {
        ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());
        assertNotNull(reference);

        return (PackageAdmin) context.getService(reference);
    }

    private static Bundle install(
            BundleContext context, String symbolicName, String header, String value)
            throws Exception {
        Manifest manifest = manifest(symbolicName);
        manifest.getMainAttributes().putValue(header, value);
        InputStream bundleJar = jar(manifest);

        return context.installBundle("test:" + symbolicName, bundleJar);
    }

    private static List<String> recordBundleEvents(BundleContext context) {
        List<String> events = Collections.synchronizedList(new ArrayList<>());
        context.addBundleListener(
                (SynchronousBundleListener)
                        event -> {
                            String name = event.getBundle().getSymbolicName();
                            if (event.getType() == BundleEvent.STOPPED) {
                                events.add("STOPPED " + name);
                            } else if (event.getType() == BundleEvent.STARTED) {
                                events.add("STARTED " + name);
                            }
                        });

        return events;
    }

    private static void refreshAndWait(
            BundleContext context, PackageAdmin packageAdmin, Bundle[] bundles)
            throws InterruptedException {
        CountDownLatch refreshed = new CountDownLatch(1);
        context.addFrameworkListener(
                event -> {
                    if (event.getType() == FrameworkEvent.PACKAGES_REFRESHED) {
                        refreshed.countDown();
                    }
                });

        packageAdmin.refreshPackages(bundles);

        assertTrue(refreshed.await(30, TimeUnit.SECONDS));
    }

    private static void stop(Framework framework) throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }
}
