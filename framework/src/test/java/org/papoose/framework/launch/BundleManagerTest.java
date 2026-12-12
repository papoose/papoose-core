// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.launch.Framework;
import org.papoose.core.PapooseConstants;
import org.papoose.core.PapooseFrameworkFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/** Tests the bundle manager of the framework. */
public class BundleManagerTest {
    private static final String EXPORTER_LOCATION = "test:exporter";
    private static final String IMPORTER_LOCATION = "test:importer";
    private static final String SHARED_PACKAGE = "com.acme.shared";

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
