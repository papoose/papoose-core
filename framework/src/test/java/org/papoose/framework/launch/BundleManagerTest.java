// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.papoose.framework.launch.TestBundles.startIgnoringFailure;

import com.acme.fixture.Marker;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.launch.Framework;
import org.papoose.core.PapooseConstants;
import org.papoose.core.PapooseFrameworkFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/** Tests the bundle manager of the framework. */
public class BundleManagerTest {
    private static final String EXPORTER_LOCATION = "test:exporter";
    private static final String IMPORTER_LOCATION = "test:importer";
    private static final String SHARED_PACKAGE = "com.acme.shared";
    private static final String MARKER_PACKAGE = Marker.class.getPackage().getName();
    private static final int EXPORTER_COUNT = 8;

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Framework framework;
    private BundleContext context;

    @Before
    public void setUp() throws Exception {
        Map<String, String> configuration = new HashMap<>();
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_STORE_TYPE, "MEMORY");

        framework = new PapooseFrameworkFactory().newFramework(configuration);
        framework.init();
        framework.start();

        context = framework.getBundleContext();
    }

    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 60000)
    public void installAfterUninstallOfExporterInUseInstallsNewBundle() throws Exception {
        Bundle exporter = context.installBundle(EXPORTER_LOCATION, exporterJar());
        Bundle importer = context.installBundle(IMPORTER_LOCATION, importerJar());
        exporter.start();
        importer.start();
        assertEquals(Bundle.ACTIVE, importer.getState());

        exporter.uninstall();
        Bundle reinstalled = context.installBundle(EXPORTER_LOCATION, exporterJar());

        assertNotSame(exporter, reinstalled);
        assertEquals(Bundle.INSTALLED, reinstalled.getState());
    }

    @Test(timeout = 60000)
    public void startOfImporterResolvesUnresolvedExporter() throws Exception {
        Bundle exporter = context.installBundle(EXPORTER_LOCATION, exporterJar());
        Bundle importer = context.installBundle(IMPORTER_LOCATION, importerJar());

        importer.start();

        assertEquals(Bundle.ACTIVE, importer.getState());
        assertEquals(Bundle.RESOLVED, exporter.getState());
    }

    @Test(timeout = 60000)
    public void startOfBundleThatExportsAndImportsResolvesWithUnresolvedPeer() throws Exception {
        Bundle first = context.installBundle("test:first", exporterImporterJar("first"));
        context.installBundle("test:second", exporterImporterJar("second"));

        first.start();

        assertEquals(Bundle.ACTIVE, first.getState());
    }

    @Test(timeout = 60000)
    public void importWiresToExporterWithHighestVersion() throws Exception {
        List<Bundle> exporters = new ArrayList<>();
        for (int version = 1; version <= EXPORTER_COUNT; version++) {
            exporters.add(installExporter("v" + version, version + ".0.0"));
        }
        Bundle importer = context.installBundle(IMPORTER_LOCATION, importerJar());

        importer.start();

        assertOnlyResolved(exporters, exporters.get(EXPORTER_COUNT - 1));
    }

    @Test(timeout = 60000)
    public void importWiresToExporterWithLowestBundleId() throws Exception {
        List<Bundle> exporters = new ArrayList<>();
        for (int index = 1; index <= EXPORTER_COUNT; index++) {
            exporters.add(installExporter("id" + index, "1.0.0"));
        }
        Bundle importer = context.installBundle(IMPORTER_LOCATION, importerJar());

        importer.start();

        assertOnlyResolved(exporters, exporters.get(0));
    }

    @Test(timeout = 60000)
    public void importWiresToResolvedExporter() throws Exception {
        Bundle resolved = installExporter("resolved", "1.0.0");
        resolved.start();
        List<Bundle> unresolved = new ArrayList<>();
        for (int version = 2; version <= EXPORTER_COUNT; version++) {
            unresolved.add(installExporter("unresolved" + version, version + ".0.0"));
        }
        Bundle importer = context.installBundle(IMPORTER_LOCATION, importerJar());

        importer.start();

        for (Bundle exporter : unresolved) {
            assertEquals(exporter.getSymbolicName(), Bundle.INSTALLED, exporter.getState());
        }
    }

    @Test(timeout = 60000)
    public void importDoesNotWireToUninstalledExporterOfUninstalledImporter() throws Exception {
        Bundle oldExporter = installExporter("old", "1.0.0");
        Bundle oldImporter = context.installBundle(IMPORTER_LOCATION, importerJar());
        oldImporter.start();
        oldImporter.uninstall();
        oldExporter.uninstall();
        Bundle newExporter = installExporter("new", "1.0.0");
        Bundle newImporter = context.installBundle(IMPORTER_LOCATION, importerJar());

        newImporter.start();

        assertEquals(Bundle.RESOLVED, newExporter.getState());
    }

    @Test(timeout = 60000)
    public void importerResolvesAgainstExporterUninstalledBeforeItsLastImporter() throws Exception {
        Bundle exporter = context.installBundle(EXPORTER_LOCATION, exporterJar());
        Bundle importer = context.installBundle(IMPORTER_LOCATION, importerJar());
        exporter.start();
        importer.start();
        exporter.uninstall();
        importer.uninstall();
        Bundle newImporter = context.installBundle("test:new-importer", importerJar());

        startIgnoringFailure(newImporter);

        assertEquals(Bundle.ACTIVE, newImporter.getState());
    }

    @Test(timeout = 60000)
    public void uninstallOfLastImporterKeepsChainOfUninstalledExporters() throws Exception {
        Manifest first = manifest("org.papoose.test.e0");
        first.getMainAttributes().putValue("Export-Package", "com.acme.q");
        Manifest second = manifest("org.papoose.test.e1");
        second.getMainAttributes().putValue("Export-Package", "com.acme.p");
        second.getMainAttributes().putValue("Import-Package", "com.acme.q");
        Manifest third = manifest("org.papoose.test.i");
        third.getMainAttributes().putValue("Import-Package", "com.acme.p");
        Bundle e0 = context.installBundle("test:e0", jar(first));
        Bundle e1 = context.installBundle("test:e1", jar(second));
        Bundle importer = context.installBundle("test:i", jar(third));
        e0.start();
        e1.start();
        importer.start();
        e0.uninstall();
        e1.uninstall();
        importer.uninstall();
        Manifest fourth = manifest("org.papoose.test.new");
        fourth.getMainAttributes().putValue("Import-Package", "com.acme.q");
        Bundle newImporter = context.installBundle("test:new", jar(fourth));

        startIgnoringFailure(newImporter);

        assertEquals(Bundle.ACTIVE, newImporter.getState());
    }

    @Test(timeout = 60000)
    public void uninstalledExporterInUseIsNotLoadedAfterRestart() throws Exception {
        Framework fileFramework = TestBundles.startFrameworkWithServices(storage.getRoot());
        BundleContext fileContext = fileFramework.getBundleContext();
        Bundle exporter = fileContext.installBundle(EXPORTER_LOCATION, exporterJar());
        Bundle importer = fileContext.installBundle(IMPORTER_LOCATION, importerJar());
        importer.start();
        exporter.uninstall();
        fileFramework.stop();
        fileFramework.waitForStop(0);

        Framework restarted = TestBundles.startFrameworkWithServices(storage.getRoot());
        try {
            BundleContext restartedContext = restarted.getBundleContext();

            assertNull(restartedContext.getBundle(exporter.getBundleId()));
            assertNotNull(restartedContext.getBundle(importer.getBundleId()));
        } finally {
            restarted.stop();
            restarted.waitForStop(0);
        }
    }

    @Test(timeout = 60000)
    public void uninstalledExporterInUseIsNotLoadedAtLaunchWithoutStop() throws Exception {
        Framework first = TestBundles.startFrameworkWithServices(storage.getRoot());
        try {
            BundleContext firstContext = first.getBundleContext();
            Bundle exporter = firstContext.installBundle(EXPORTER_LOCATION, exporterJar());
            Bundle importer = firstContext.installBundle(IMPORTER_LOCATION, importerJar());
            importer.start();
            exporter.uninstall();

            Framework second = TestBundles.startFrameworkWithServices(storage.getRoot());
            try {
                BundleContext secondContext = second.getBundleContext();

                assertNull(secondContext.getBundle(exporter.getBundleId()));
                assertNotNull(secondContext.getBundle(importer.getBundleId()));
            } finally {
                second.stop();
                second.waitForStop(0);
            }
        } finally {
            first.stop();
            first.waitForStop(0);
        }
    }

    @Test(timeout = 60000)
    public void restartRemovesStoreOfUninstalledExporterInUse() throws Exception {
        Framework fileFramework = TestBundles.startFrameworkWithServices(storage.getRoot());
        try {
            BundleContext fileContext = fileFramework.getBundleContext();
            Manifest exporterManifest = manifest("org.papoose.test.exporter");
            exporterManifest.getMainAttributes().putValue("Export-Package", MARKER_PACKAGE);
            Manifest importerManifest = manifest("org.papoose.test.importer");
            importerManifest.getMainAttributes().putValue("Import-Package", MARKER_PACKAGE);
            Bundle exporter =
                    fileContext.installBundle(
                            EXPORTER_LOCATION, TestBundles.jar(exporterManifest, Marker.class));
            Bundle importer = fileContext.installBundle(IMPORTER_LOCATION, jar(importerManifest));
            importer.start();
            exporter.uninstall();
            fileFramework.stop();
            fileFramework.waitForStop(0);

            fileFramework.start();

            File bundleStore =
                    new File(storage.getRoot(), "papoose/bundles/" + exporter.getBundleId());
            assertFalse(bundleStore.exists());
            BundleContext restartedContext = fileFramework.getBundleContext();
            assertNull(restartedContext.getBundle(exporter.getBundleId()));
            Bundle restartedImporter = restartedContext.getBundle(importer.getBundleId());
            assertEquals(Bundle.INSTALLED, restartedImporter.getState());
        } finally {
            fileFramework.stop();
            fileFramework.waitForStop(0);
        }
    }

    @Test(timeout = 60000)
    public void uninstallOfFragmentSetsUninstalled() throws Exception {
        Manifest manifest = manifest("org.papoose.test.fragment");
        manifest.getMainAttributes().putValue("Fragment-Host", "h");
        Bundle fragment = context.installBundle("test:fragment", jar(manifest));

        fragment.uninstall();

        assertEquals(Bundle.UNINSTALLED, fragment.getState());
    }

    @Test(timeout = 60000)
    public void serviceEventsDoNotFailForUninstalledExporterInUse() throws Exception {
        Bundle exporter = context.installBundle(EXPORTER_LOCATION, exporterJar());
        Bundle importer = context.installBundle(IMPORTER_LOCATION, importerJar());
        importer.start();
        exporter.uninstall();
        assertEquals(Bundle.UNINSTALLED, exporter.getState());

        ServiceRegistration registration =
                context.registerService(Runnable.class.getName(), (Runnable) () -> {}, null);
        registration.setProperties(new Hashtable<String, Object>());
        registration.unregister();
    }

    private Bundle installExporter(String name, String version) throws Exception {
        Manifest manifest = manifest("org.papoose.test.exporter." + name);
        manifest.getMainAttributes()
                .putValue("Export-Package", SHARED_PACKAGE + ";version=" + version);

        return context.installBundle("test:exporter:" + name, jar(manifest));
    }

    private static void assertOnlyResolved(List<Bundle> exporters, Bundle expected) {
        for (Bundle exporter : exporters) {
            int state = exporter == expected ? Bundle.RESOLVED : Bundle.INSTALLED;
            assertEquals(exporter.getSymbolicName(), state, exporter.getState());
        }
    }

    private static InputStream exporterImporterJar(String name) throws IOException {
        Manifest manifest = manifest("org.papoose.test." + name);
        manifest.getMainAttributes().putValue("Export-Package", SHARED_PACKAGE);
        manifest.getMainAttributes().putValue("Import-Package", SHARED_PACKAGE);

        return jar(manifest);
    }

    private static InputStream exporterJar() throws IOException {
        Manifest manifest = manifest("org.papoose.test.exporter");
        manifest.getMainAttributes().putValue("Export-Package", SHARED_PACKAGE);

        return jar(manifest);
    }

    private static InputStream importerJar() throws IOException {
        Manifest manifest = manifest("org.papoose.test.importer");
        manifest.getMainAttributes().putValue("Import-Package", SHARED_PACKAGE);

        return jar(manifest);
    }

    private static Manifest manifest(String symbolicName) {
        Manifest manifest = new Manifest();
        Attributes attributes = manifest.getMainAttributes();
        attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        attributes.putValue("Bundle-ManifestVersion", "2");
        attributes.putValue("Bundle-SymbolicName", symbolicName);
        attributes.putValue("Bundle-Version", "1.0.0");

        return manifest;
    }

    private static InputStream jar(Manifest manifest) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            out.flush();
        }

        return new ByteArrayInputStream(bytes.toByteArray());
    }
}
