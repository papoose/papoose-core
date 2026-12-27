// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.packageAdmin;

import com.acme.fixture.fragment.FragmentMarker;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.ExportedPackage;
import org.osgi.service.packageadmin.PackageAdmin;

import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.Manifest;

/** Tests the exports that a fragment adds to its host. */
public class FragmentExportTest {
    private static final String PACKAGE = FragmentMarker.class.getPackage().getName();

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Framework framework;
    private BundleContext context;
    private PackageAdmin packageAdmin;

    @Before
    public void setUp() throws Exception {
        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();
        packageAdmin = packageAdmin(context);
    }

    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 60000)
    public void importerWiresToExportOfAttachedFragment() throws Exception {
        Bundle host = startHostWithFragment();
        Bundle importer = installImporter();

        importer.start();

        Class<?> marker = importer.loadClass(FragmentMarker.class.getName());
        assertSame(host, packageAdmin.getBundle(marker));
    }

    @Test(timeout = 60000)
    public void exportedPackagesOfHostIncludeFragmentExportsOnce() throws Exception {
        Manifest fragmentManifest = manifest("f");
        fragmentManifest.getMainAttributes().putValue("Fragment-Host", "h");
        fragmentManifest
                .getMainAttributes()
                .putValue("Export-Package", "p;version=2.0,q;version=1.0");
        InputStream fragmentJar = jar(fragmentManifest);
        context.installBundle("test:f", fragmentJar);
        Manifest hostManifest = manifest("h");
        hostManifest.getMainAttributes().putValue("Export-Package", "p;version=1.0,q;version=1.0");
        InputStream hostJar = jar(hostManifest);
        Bundle host = context.installBundle("test:h", hostJar);

        assertTrue(packageAdmin.resolveBundles(new Bundle[] {host}));

        ExportedPackage[] exports = packageAdmin.getExportedPackages(host);
        assertNotNull(exports);
        assertEquals(3, exports.length);
        Set<String> names = new HashSet<>();
        for (ExportedPackage export : exports) {
            names.add(export.getName() + " " + export.getVersion());
            assertSame(host, export.getExportingBundle());
        }
        Set<String> expected = new HashSet<>();
        expected.add("p 1.0.0");
        expected.add("p 2.0.0");
        expected.add("q 1.0.0");
        assertEquals(expected, names);
    }

    @Test(timeout = 60000)
    public void uninstalledHostStaysWhileFragmentExportIsImported() throws Exception {
        Bundle host = startHostWithFragment();
        Bundle fragment = context.getBundle(1);
        Bundle importer = installImporter();
        importer.start();

        host.uninstall();
        fragment.uninstall();

        Class<?> marker = importer.loadClass(FragmentMarker.class.getName());
        assertSame(host, packageAdmin.getBundle(marker));
        ExportedPackage export = packageAdmin.getExportedPackage(PACKAGE);
        assertNotNull(export);
        assertSame(host, export.getExportingBundle());
        assertTrue(export.isRemovalPending());
    }

    @Test(timeout = 60000)
    public void importerResolvesHostToWireToExportOfFragment() throws Exception {
        Bundle host = installHostWithFragment();
        Bundle importer = installImporter();

        importer.start();

        assertEquals(Bundle.RESOLVED, host.getState());
        Class<?> marker = importer.loadClass(FragmentMarker.class.getName());
        assertSame(host, packageAdmin.getBundle(marker));
    }

    @Test(timeout = 60000)
    public void bundleThatRequiresHostGetsExportOfFragment() throws Exception {
        Manifest fragmentManifest = manifest("f");
        fragmentManifest.getMainAttributes().putValue("Fragment-Host", "h");
        fragmentManifest.getMainAttributes().putValue("Export-Package", PACKAGE);
        InputStream fragmentJar = jar(fragmentManifest, FragmentMarker.class);
        context.installBundle("test:f", fragmentJar);
        InputStream hostJar = jar(manifest("h"));
        Bundle host = context.installBundle("test:h", hostJar);
        host.start();
        Manifest manifest = manifest("requirer");
        manifest.getMainAttributes().putValue("Require-Bundle", "h");
        InputStream requirerJar = jar(manifest);
        Bundle requirer = context.installBundle("test:requirer", requirerJar);

        requirer.start();

        Class<?> marker = requirer.loadClass(FragmentMarker.class.getName());
        assertSame(host, packageAdmin.getBundle(marker));
    }

    @Test(timeout = 60000)
    public void importOfFragmentExportOfOneHostDoesNotKeepOtherHost() throws Exception {
        Manifest fragmentManifest = manifest("f");
        fragmentManifest.getMainAttributes().putValue("Fragment-Host", "h");
        fragmentManifest.getMainAttributes().putValue("Export-Package", PACKAGE + ";version=2.0");
        InputStream fragmentJar = jar(fragmentManifest, FragmentMarker.class);
        Bundle fragment = context.installBundle("test:f", fragmentJar);
        InputStream oldJar = jar(manifest("h", "1.0.0"));
        Bundle oldHost = context.installBundle("test:h1", oldJar);
        InputStream newJar = jar(manifest("h", "2.0.0"));
        Bundle newHost = context.installBundle("test:h2", newJar);
        assertTrue(packageAdmin.resolveBundles(new Bundle[] {oldHost, newHost}));
        Manifest importerManifest = manifest("importer");
        importerManifest
                .getMainAttributes()
                .putValue("Import-Package", PACKAGE + ";bundle-version=\"[2.0,3.0)\"");
        InputStream importerJar = jar(importerManifest);
        Bundle importer = context.installBundle("test:importer", importerJar);
        importer.start();
        Class<?> marker = importer.loadClass(FragmentMarker.class.getName());
        assertSame(newHost, packageAdmin.getBundle(marker));

        oldHost.uninstall();

        assertNull(packageAdmin.getExportedPackages(oldHost));
        assertArrayEquals(new Bundle[] {newHost}, packageAdmin.getHosts(fragment));
    }

    @Test(timeout = 60000)
    public void fragmentExportWiredThroughLaterHostAttachesToThatHost() throws Exception {
        Manifest fragmentManifest = manifest("f");
        fragmentManifest.getMainAttributes().putValue("Fragment-Host", "h");
        fragmentManifest.getMainAttributes().putValue("Export-Package", PACKAGE);
        InputStream fragmentJar = jar(fragmentManifest, FragmentMarker.class);
        Bundle fragment = context.installBundle("test:f", fragmentJar);
        Manifest oldManifest = manifest("h", "1.0.0");
        oldManifest.getMainAttributes().putValue("Export-Package", "q");
        InputStream oldJar = jar(oldManifest);
        Bundle oldHost = context.installBundle("test:h1", oldJar);
        InputStream newJar = jar(manifest("h", "2.0.0"));
        Bundle newHost = context.installBundle("test:h2", newJar);
        Manifest importerManifest = manifest("importer");
        importerManifest
                .getMainAttributes()
                .putValue("Import-Package", "q," + PACKAGE + ";bundle-version=\"[2.0,3.0)\"");
        InputStream importerJar = jar(importerManifest);
        Bundle importer = context.installBundle("test:importer", importerJar);

        importer.start();

        assertEquals(Bundle.RESOLVED, oldHost.getState());
        Class<?> marker = importer.loadClass(FragmentMarker.class.getName());
        assertSame(newHost, packageAdmin.getBundle(marker));
        assertArrayEquals(new Bundle[] {newHost}, packageAdmin.getHosts(fragment));
    }

    private Bundle installHostWithFragment() throws Exception {
        Manifest fragmentManifest = manifest("f");
        fragmentManifest.getMainAttributes().putValue("Fragment-Host", "h");
        fragmentManifest.getMainAttributes().putValue("Export-Package", PACKAGE + ";version=2.0");
        InputStream fragmentJar = jar(fragmentManifest, FragmentMarker.class);
        Bundle fragment = context.installBundle("test:f", fragmentJar);
        assertEquals(1, fragment.getBundleId());
        Manifest hostManifest = manifest("h");
        hostManifest.getMainAttributes().putValue("Export-Package", PACKAGE + ";version=1.0");
        InputStream hostJar = jar(hostManifest);

        return context.installBundle("test:h", hostJar);
    }

    private Bundle startHostWithFragment() throws Exception {
        Bundle host = installHostWithFragment();

        host.start();

        return host;
    }

    private Bundle installImporter() throws Exception {
        Manifest manifest = manifest("importer");
        manifest.getMainAttributes().putValue("Import-Package", PACKAGE + ";version=\"2.0\"");
        InputStream importerJar = jar(manifest);

        return context.installBundle("test:importer", importerJar);
    }
}
