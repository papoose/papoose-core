// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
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
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.Version;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.ExportedPackage;
import org.osgi.service.packageadmin.PackageAdmin;

import java.io.InputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/** Tests the {@link ExportedPackage} objects of the package admin service. */
public class PackageAdminExportedPackageTest {
    private static final String PACKAGE = "com.acme.shared";

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Framework framework;
    private BundleContext context;
    private PackageAdmin packageAdmin;

    @Before
    public void setUp() throws Exception {
        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();
        ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());
        assertNotNull(reference);
        packageAdmin = (PackageAdmin) context.getService(reference);
    }

    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 60000)
    public void exportedPackageOfUninstalledExporterIsRemovalPending() throws Exception {
        Bundle exporter = install("exporter", "Export-Package", PACKAGE);
        Bundle importer = install("importer", "Import-Package", PACKAGE);
        exporter.start();
        importer.start();
        ExportedPackage before = packageAdmin.getExportedPackage(PACKAGE);
        assertFalse(before.isRemovalPending());

        exporter.uninstall();

        ExportedPackage after = packageAdmin.getExportedPackage(PACKAGE);
        assertTrue(before.isRemovalPending());
        assertTrue(after.isRemovalPending());
        assertSame(exporter, before.getExportingBundle());
        assertSame(exporter, after.getExportingBundle());
    }

    @Test(timeout = 60000)
    public void exportedPackageOfUpdatedExporterIsRemovalPending() throws Exception {
        Bundle exporter = install("exporter", "Export-Package", PACKAGE);
        Bundle importer = install("importer", "Import-Package", PACKAGE);
        exporter.start();
        importer.start();
        Manifest manifest = manifest("exporter");
        manifest.getMainAttributes().putValue("Export-Package", PACKAGE);
        InputStream update = jar(manifest);

        exporter.update(update);

        ExportedPackage[] exports = packageAdmin.getExportedPackages(exporter);
        assertNotNull(exports);
        assertEquals(2, exports.length);
        int pending = 0;
        for (ExportedPackage export : exports) {
            assertEquals(PACKAGE, export.getName());
            if (export.isRemovalPending()) {
                pending++;
            }
        }
        assertEquals(1, pending);
    }

    @Test(timeout = 60000)
    public void exportedPackageIsStaleAfterRefresh() throws Exception {
        Bundle exporter = install("exporter", "Export-Package", PACKAGE);
        Bundle importer = install("importer", "Import-Package", PACKAGE);
        exporter.start();
        importer.start();
        ExportedPackage export = packageAdmin.getExportedPackage(PACKAGE);
        Version version = export.getVersion();
        exporter.uninstall();

        refreshAndWait(new Bundle[] {exporter});

        assertNull(export.getExportingBundle());
        assertNull(export.getImportingBundles());
        assertTrue(export.isRemovalPending());
        assertEquals(PACKAGE, export.getName());
        assertEquals(version, export.getVersion());
    }

    @Test(timeout = 60000)
    public void uninstalledUnusedExporterHasNoExportedPackages() throws Exception {
        Bundle exporter = install("exporter", "Export-Package", PACKAGE);
        exporter.start();
        assertEquals(1, packageAdmin.getExportedPackages(exporter).length);

        exporter.uninstall();

        assertNull(packageAdmin.getExportedPackages(exporter));
    }

    @Test(timeout = 60000)
    public void uninstalledExporterKeepsTheExportedPackagesThatAreInUse() throws Exception {
        Bundle exporter = install("exporter", "Export-Package", PACKAGE);
        Bundle importer = install("importer", "Import-Package", PACKAGE);
        exporter.start();
        importer.start();

        exporter.uninstall();

        ExportedPackage[] exports = packageAdmin.getExportedPackages(exporter);
        assertEquals(1, exports.length);
        assertSame(exporter, exports[0].getExportingBundle());
    }

    @Test(timeout = 60000)
    public void exportedPackageIsStaleAfterUninstallOfUnusedExporter() throws Exception {
        Bundle exporter = install("exporter", "Export-Package", PACKAGE);
        exporter.start();
        ExportedPackage export = packageAdmin.getExportedPackage(PACKAGE);

        exporter.uninstall();

        assertNull(export.getExportingBundle());
        assertNull(export.getImportingBundles());
        assertTrue(export.isRemovalPending());
    }

    @Test(timeout = 60000)
    public void substitutedExportIsNotAnExportedPackage() throws Exception {
        Bundle first = install("first", "Export-Package", PACKAGE + ";version=1.0.1");
        first.start();
        Manifest manifest = manifest("second");
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Export-Package", PACKAGE + ";version=1.0.2");
        attributes.putValue("Import-Package", PACKAGE);
        InputStream secondJar = jar(manifest);
        Bundle second = context.installBundle("test:second", secondJar);

        second.start();

        ExportedPackage export = packageAdmin.getExportedPackage(PACKAGE);
        assertSame(first, export.getExportingBundle());
        assertEquals(new Version("1.0.1"), export.getVersion());
        ExportedPackage[] byName = packageAdmin.getExportedPackages(PACKAGE);
        assertEquals(1, byName.length);
        ExportedPackage[] bySecond = packageAdmin.getExportedPackages(second);
        if (bySecond != null) {
            for (ExportedPackage candidate : bySecond) {
                assertFalse(PACKAGE.equals(candidate.getName()));
            }
        }
    }

    @Test(timeout = 60000)
    public void getExportedPackageReportsImportingBundles() throws Exception {
        Bundle exporter = install("exporter", "Export-Package", PACKAGE);
        Bundle one = install("one", "Import-Package", PACKAGE);
        Bundle two = install("two", "Import-Package", PACKAGE);
        exporter.start();
        one.start();
        two.start();

        ExportedPackage export = packageAdmin.getExportedPackage(PACKAGE);
        ExportedPackage[] byName = packageAdmin.getExportedPackages(PACKAGE);

        Set<Bundle> expected = new HashSet<>(Arrays.asList(one, two));
        assertEquals(expected, bundles(export.getImportingBundles()));
        assertEquals(expected, bundles(byName[0].getImportingBundles()));
    }

    @Test(timeout = 60000)
    public void importingBundlesIncludeRequiringBundle() throws Exception {
        Bundle required = install("required", "Export-Package", PACKAGE);
        Bundle requiring = install("requiring", "Require-Bundle", "required");
        required.start();
        requiring.start();

        ExportedPackage export = packageAdmin.getExportedPackage(PACKAGE);

        assertSame(required, export.getExportingBundle());
        assertEquals(singleton(requiring), bundles(export.getImportingBundles()));
    }

    @Test(timeout = 60000)
    public void importingBundlesFollowLaterWiring() throws Exception {
        Bundle exporter = install("exporter", "Export-Package", PACKAGE);
        exporter.start();
        ExportedPackage export = packageAdmin.getExportedPackage(PACKAGE);
        assertEquals(0, export.getImportingBundles().length);
        Bundle importer = install("importer", "Import-Package", PACKAGE);

        importer.start();

        assertEquals(singleton(importer), bundles(export.getImportingBundles()));
    }

    @Test(timeout = 60000)
    public void uninstallKeepsExportsOfRequiredBundle() throws Exception {
        Bundle required = install("required", "Export-Package", PACKAGE);
        Bundle requiring = install("requiring", "Require-Bundle", "required");
        required.start();
        requiring.start();

        required.uninstall();

        ExportedPackage export = packageAdmin.getExportedPackage(PACKAGE);
        assertNotNull(export);
        assertEquals(Bundle.ACTIVE, requiring.getState());
        assertTrue(export.isRemovalPending());
        assertEquals(singleton(requiring), bundles(export.getImportingBundles()));
    }

    @Test(timeout = 60000)
    public void refreshRemovesUninstalledRequiredBundle() throws Exception {
        Bundle required = install("required", "Export-Package", PACKAGE);
        Bundle requiring = install("requiring", "Require-Bundle", "required");
        required.start();
        requiring.start();
        required.uninstall();

        refreshAndWait(null);

        assertNull(packageAdmin.getExportedPackage(PACKAGE));
        assertEquals(Bundle.INSTALLED, requiring.getState());
    }

    private Bundle install(String symbolicName, String header, String value) throws Exception {
        Manifest manifest = manifest(symbolicName);
        manifest.getMainAttributes().putValue(header, value);
        InputStream bundleJar = jar(manifest);

        return context.installBundle("test:" + symbolicName, bundleJar);
    }

    private void refreshAndWait(Bundle[] bundles) throws InterruptedException {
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

    private static Set<Bundle> bundles(Bundle[] bundles) {
        assertNotNull(bundles);

        return new HashSet<>(Arrays.asList(bundles));
    }

    private static Set<Bundle> singleton(Bundle bundle) {
        Set<Bundle> result = new HashSet<>();
        result.add(bundle);

        return result;
    }
}
