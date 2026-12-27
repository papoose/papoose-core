// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;
import com.acme.fixture.fragment.FragmentMarker;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.launch.Framework;
import org.papoose.core.BundleClassLoader;
import org.papoose.core.Wire;

import java.io.InputStream;
import java.util.Iterator;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/** Tests the wires of a bundle class loader when a dynamic import adds a wire. */
public class DynamicWireTest {
    private static final String STATIC_PACKAGE = "com.acme.other";

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Framework framework;
    private BundleContext context;

    @Before
    public void setUp() throws Exception {
        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();
    }

    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 60000)
    public void wiresCanBeReadWhileADynamicImportAddsAWire() throws Exception {
        String markerPackage = Marker.class.getPackage().getName();
        Manifest staticManifest = manifest("exporter.static");
        staticManifest.getMainAttributes().putValue("Export-Package", STATIC_PACKAGE);
        InputStream staticJar = jar(staticManifest);
        context.installBundle("test:exporter.static", staticJar);
        Manifest markerManifest = manifest("exporter.marker");
        markerManifest.getMainAttributes().putValue("Export-Package", markerPackage);
        InputStream markerJar = jar(markerManifest, Marker.class);
        context.installBundle("test:exporter.marker", markerJar);
        Manifest importerManifest = manifest("importer");
        Attributes importerAttributes = importerManifest.getMainAttributes();
        importerAttributes.putValue("Import-Package", STATIC_PACKAGE);
        importerAttributes.putValue("DynamicImport-Package", markerPackage);
        InputStream importerJar = jar(importerManifest, FragmentMarker.class);
        Bundle importer = context.installBundle("test:importer", importerJar);
        importer.start();
        Class<?> ownClass = importer.loadClass(FragmentMarker.class.getName());
        BundleClassLoader classLoader = (BundleClassLoader) ownClass.getClassLoader();
        Set<Wire> wires = classLoader.getWires();
        Iterator<Wire> iterator = wires.iterator();

        // The dynamic import adds a wire to the exporter of the class.
        importer.loadClass(Marker.class.getName());

        assertEquals(2, wires.size());
        assertNotNull(iterator.next());
    }

    @Test(timeout = 60000)
    public void dynamicImportResolvesAfterAttachedFragmentIsUninstalled() throws Exception {
        String markerPackage = Marker.class.getPackage().getName();
        Manifest exporterManifest = manifest("exporter.marker");
        exporterManifest.getMainAttributes().putValue("Export-Package", markerPackage);
        InputStream exporterJar = jar(exporterManifest, Marker.class);
        context.installBundle("test:exporter.marker", exporterJar);
        Manifest fragmentManifest = manifest("fragment");
        fragmentManifest.getMainAttributes().putValue("Fragment-Host", "host");
        InputStream fragmentJar = jar(fragmentManifest, FragmentMarker.class);
        Bundle fragment = context.installBundle("test:fragment", fragmentJar);
        Manifest hostManifest = manifest("host");
        hostManifest.getMainAttributes().putValue("DynamicImport-Package", markerPackage);
        InputStream hostJar = jar(hostManifest);
        Bundle host = context.installBundle("test:host", hostJar);
        host.start();
        fragment.uninstall();

        Class<?> marker = host.loadClass(Marker.class.getName());

        assertNotNull(marker);
    }
}
