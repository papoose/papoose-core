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
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.AdminPermission;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;
import org.osgi.service.startlevel.StartLevel;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.Permission;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.jar.Manifest;

/** Tests the update of bundles. */
public class BundleUpdateTest {
    private static final String SHARED_PACKAGE = "com.acme.shared";
    private static final String OTHER_PACKAGE = "com.acme.other";
    private static final String MARKER_PACKAGE = Marker.class.getPackage().getName();

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private Framework framework;
    private BundleContext context;

    @Before
    public void setUp() throws Exception {
        File storage = folder.newFolder("storage");
        framework = TestBundles.startFrameworkWithServices(storage);
        context = framework.getBundleContext();
    }

    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 60000)
    public void importerResolvesAgainstExportOfUpdatedBundle() throws Exception {
        Bundle bundle = install("exporter", null, null);

        bundle.update(bundleJar("exporter", "Export-Package", SHARED_PACKAGE));

        Bundle importer = install("importer", "Import-Package", SHARED_PACKAGE);
        importer.start();
        assertEquals(Bundle.ACTIVE, importer.getState());
    }

    @Test(timeout = 60000)
    public void updateFiresUpdatedEventAndKeepsBundleId() throws Exception {
        Bundle bundle = install("old.name", null, null);
        long bundleId = bundle.getBundleId();
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.update(bundleJar("new.name", null, null));

        assertEquals(Collections.singletonList("UPDATED"), events.get());
        assertEquals(bundleId, bundle.getBundleId());
        assertEquals("new.name", bundle.getSymbolicName());
    }

    @Test(timeout = 60000)
    public void unusedExportOfOldVersionIsRemovedByUpdate() throws Exception {
        Bundle exporter = install("exporter", "Export-Package", SHARED_PACKAGE);

        exporter.update(bundleJar("exporter", "Export-Package", OTHER_PACKAGE));

        Bundle sharedImporter = install("shared.importer", "Import-Package", SHARED_PACKAGE);
        try {
            sharedImporter.start();
            fail("The old export must not be available after the update");
        } catch (BundleException expected) {
            assertEquals(Bundle.INSTALLED, sharedImporter.getState());
        }
        Bundle otherImporter = install("other.importer", "Import-Package", OTHER_PACKAGE);
        otherImporter.start();
        assertEquals(Bundle.ACTIVE, otherImporter.getState());
    }

    @Test(timeout = 60000)
    public void usedExportOfOldVersionStaysForNewImporterAfterUpdate() throws Exception {
        Bundle exporter = installMarkerExporter();
        Bundle importer = install("importer", "Import-Package", MARKER_PACKAGE);
        importer.start();
        BundleEvents events = BundleEvents.record(context, exporter);

        exporter.update(bundleJar("exporter", null, null));

        assertEquals(Collections.singletonList("UPDATED"), events.get());
        assertNotNull(importer.loadClass(Marker.class.getName()));
        Bundle lateImporter = install("late.importer", "Import-Package", MARKER_PACKAGE);
        lateImporter.start();
        assertEquals(Bundle.ACTIVE, lateImporter.getState());
    }

    @Test(timeout = 60000)
    public void requiredExportOfOldVersionStaysForRequiringBundleAfterUpdate() throws Exception {
        Bundle exporter = installMarkerExporter();
        exporter.start();
        Bundle requirer = install("requirer", "Require-Bundle", "exporter");
        requirer.start();
        assertNotNull(requirer.loadClass(Marker.class.getName()));

        exporter.update(bundleJar("exporter", null, null));

        assertNotNull(requirer.loadClass(Marker.class.getName()));
    }

    @Test(timeout = 60000)
    public void dynamicallyImportedExportOfOldVersionStaysAfterUpdate() throws Exception {
        Bundle exporter = installMarkerExporter();
        Bundle importer = install("importer", "DynamicImport-Package", MARKER_PACKAGE);
        importer.start();
        assertNotNull(importer.loadClass(Marker.class.getName()));

        exporter.update(bundleJar("exporter", null, null));

        assertNotNull(importer.loadClass(Marker.class.getName()));
        Bundle lateImporter = install("late.importer", "Import-Package", MARKER_PACKAGE);
        lateImporter.start();
        assertEquals(Bundle.ACTIVE, lateImporter.getState());
    }

    @Test(timeout = 60000)
    public void refreshRemovesUsedExportOfOldVersion() throws Exception {
        Bundle exporter = installMarkerExporter();
        Bundle importer = install("importer", "Import-Package", MARKER_PACKAGE);
        importer.start();
        exporter.update(bundleJar("exporter", null, null));

        refreshAndWait();

        assertNotEquals(Bundle.ACTIVE, importer.getState());
        Bundle lateImporter = install("late.importer", "Import-Package", MARKER_PACKAGE);
        try {
            lateImporter.start();
            fail("The old export must not be available after the refresh");
        } catch (BundleException expected) {
            assertEquals(Bundle.INSTALLED, lateImporter.getState());
        }
    }

    @Test(timeout = 60000)
    public void updateOfActiveBundleStopsUpdatesAndStartsIt() throws Exception {
        Bundle bundle = install("bundle", null, null);
        bundle.start();
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.update(bundleJar("bundle", null, null));

        List<String> expected =
                Arrays.asList("STOPPING", "STOPPED", "UPDATED", "STARTING", "STARTED");
        assertEquals(expected, events.get());
        assertEquals(Bundle.ACTIVE, bundle.getState());
    }

    @Test(timeout = 60000)
    public void updateOfTransientlyStartedBundleKeepsAutostartStopped() throws Exception {
        Bundle bundle = install("bundle", null, null);
        bundle.start(Bundle.START_TRANSIENT);
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.update(bundleJar("bundle", null, null));

        assertEquals(Bundle.ACTIVE, bundle.getState());
        List<String> recorded = events.get();
        assertTrue(recorded.indexOf("UPDATED") < recorded.indexOf("STARTED"));
        assertFalse(startLevel().isBundlePersistentlyStarted(bundle));
    }

    @Test(timeout = 60000)
    public void updateOfLazyStartingBundleKeepsItWaiting() throws Exception {
        Bundle bundle = install("lazy", "Bundle-ActivationPolicy", "lazy");
        BundleEvents events = BundleEvents.record(context, bundle);
        bundle.start(Bundle.START_ACTIVATION_POLICY);

        bundle.update(bundleJar("lazy", "Bundle-ActivationPolicy", "lazy"));

        assertEquals(Bundle.STARTING, bundle.getState());
        List<String> recorded = events.get();
        assertEquals(2, Collections.frequency(recorded, "LAZY_ACTIVATION"));
        assertFalse(recorded.contains("STARTED"));
    }

    @Test(timeout = 60000)
    public void updateOfResolvedBundleDoesNotStartIt() throws Exception {
        Bundle bundle = install("bundle", null, null);
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.update(bundleJar("bundle", null, null));

        assertEquals(Collections.singletonList("UPDATED"), events.get());
        assertEquals(Bundle.INSTALLED, bundle.getState());
    }

    @Test(timeout = 60000)
    public void updateNeedsLifecyclePermissionForNewBundle() throws Exception {
        Bundle bundle = install("old.name", null, null);
        InputStream newJar = bundleJar("new.name", null, null);
        Assume.assumeTrue(installSecurityManager(new LifecycleOnlyFor("old.name")));

        try {
            bundle.update(newJar);
            fail("The update needs the LIFECYCLE permission for the new bundle");
        } catch (SecurityException expected) {
            assertEquals("old.name", bundle.getSymbolicName());
        } finally {
            System.setSecurityManager(null);
        }
    }

    @Test(timeout = 60000)
    public void updateWithoutStreamReadsBundleUpdateLocation() throws Exception {
        File second = writeJar("second.jar", "second.name");
        Manifest manifest = manifest("first.name");
        String updateLocation = second.toURI().toString();
        manifest.getMainAttributes().putValue("Bundle-UpdateLocation", updateLocation);
        InputStream firstJar = jar(manifest);
        Bundle bundle = context.installBundle("test:first", firstJar);

        bundle.update();

        assertEquals("second.name", bundle.getSymbolicName());
    }

    @Test(timeout = 60000)
    public void updateWithoutStreamReadsOriginalLocation() throws Exception {
        File file = writeJar("bundle.jar", "first.name");
        String location = file.toURI().toString();
        Bundle bundle = context.installBundle(location);
        File second = writeJar("second.jar", "second.name");
        Files.copy(second.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.update();

        assertEquals("second.name", bundle.getSymbolicName());
        assertEquals(Collections.singletonList("UPDATED"), events.get());
    }

    @Test(timeout = 60000)
    public void failedUpdateRestoresActiveBundle() throws Exception {
        Bundle bundle = install("bundle", null, null);
        bundle.start();
        BundleEvents events = BundleEvents.record(context, bundle);

        try {
            bundle.update(notAJar());
            fail("An update from bytes that are not a jar must throw a BundleException");
        } catch (BundleException expected) {
            assertEquals(Bundle.ACTIVE, bundle.getState());
        }

        assertEquals("bundle", bundle.getSymbolicName());
        assertFalse(events.get().contains("UPDATED"));
    }

    @Test(timeout = 60000)
    public void failedUpdateThrowsBundleExceptionAfterRestart() throws Exception {
        Bundle bundle = install("bundle", null, null);
        bundle.start();
        BundleEvents events = BundleEvents.record(context, bundle);

        try {
            bundle.update(notAJar());
            fail("An update from bytes that are not a jar must throw a BundleException");
        } catch (BundleException expected) {
            assertTrue(events.get().contains("STARTED"));
        }
    }

    private Bundle install(String symbolicName, String header, String value) throws Exception {
        InputStream bundleJar = bundleJar(symbolicName, header, value);

        return context.installBundle("test:" + symbolicName, bundleJar);
    }

    private Bundle installMarkerExporter() throws Exception {
        Manifest manifest = manifest("exporter");
        manifest.getMainAttributes().putValue("Export-Package", MARKER_PACKAGE);
        InputStream exporterJar = jar(manifest, Marker.class);

        return context.installBundle("test:exporter", exporterJar);
    }

    private static InputStream bundleJar(String symbolicName, String header, String value)
            throws Exception {
        Manifest manifest = manifest(symbolicName);
        if (header != null) {
            manifest.getMainAttributes().putValue(header, value);
        }

        return jar(manifest);
    }

    private File writeJar(String fileName, String symbolicName) throws Exception {
        File file = folder.newFile(fileName);
        try (InputStream bundleJar = bundleJar(symbolicName, null, null)) {
            Files.copy(bundleJar, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }

        return file;
    }

    private static InputStream notAJar() {
        byte[] bytes = "not a jar".getBytes(StandardCharsets.UTF_8);

        return new ByteArrayInputStream(bytes);
    }

    private StartLevel startLevel() {
        ServiceReference reference = context.getServiceReference(StartLevel.class.getName());
        assertNotNull(reference);

        return (StartLevel) context.getService(reference);
    }

    private void refreshAndWait() throws InterruptedException {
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
    }

    /**
     * Installs a security manager.
     *
     * @param securityManager the security manager
     * @return {@code false} if the Java runtime does not let a program install a security manager
     */
    private static boolean installSecurityManager(SecurityManager securityManager) {
        try {
            System.setSecurityManager(securityManager);

            return true;
        } catch (UnsupportedOperationException e) {
            // The Java runtime does not let a program install a security manager.
            return false;
        }
    }

    /**
     * A security manager that permits each operation, except {@link AdminPermission#LIFECYCLE} for
     * a bundle with a different symbolic name than the given name.
     */
    private static class LifecycleOnlyFor extends SecurityManager {
        private final AdminPermission granted;

        LifecycleOnlyFor(String symbolicName) {
            this.granted =
                    new AdminPermission("(name=" + symbolicName + ")", AdminPermission.LIFECYCLE);
        }

        @Override
        public void checkPermission(Permission permission) {
            if (!(permission instanceof AdminPermission)) {
                return;
            }
            if (!permission.getActions().contains(AdminPermission.LIFECYCLE)) {
                return;
            }
            if (!granted.implies(permission)) {
                throw new SecurityException("No LIFECYCLE permission for " + permission);
            }
        }
    }
}
