// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.jarWithEntries;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.packageAdmin;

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
import org.osgi.service.packageadmin.PackageAdmin;
import org.osgi.service.packageadmin.RequiredBundle;

import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.jar.Manifest;

/**
 * Tests the attachment of a fragment whose imports or required bundles conflict with those of the
 * host.
 */
public class FragmentConflictTest {
    private static final String PACKAGE = Marker.class.getPackage().getName();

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
    public void fragmentWithConflictingImportDoesNotAttach() throws Exception {
        startExporters();
        Bundle fragment = installFragment("f", "Import-Package", PACKAGE + ";version=\"2.0\"");
        Bundle host = installHost("Import-Package", PACKAGE + ";version=\"[1.0,2.0)\"");

        host.start();

        assertEquals(Bundle.ACTIVE, host.getState());
        assertEquals(Bundle.INSTALLED, fragment.getState());
        assertNull(packageAdmin.getFragments(host));
        assertNull(packageAdmin.getHosts(fragment));
    }

    @Test(timeout = 60000)
    public void fragmentWithCompatibleImportAttaches() throws Exception {
        startExporters();
        Bundle high = context.getBundle(2);
        Bundle fragment =
                installFragment("f", "Import-Package", PACKAGE + ";version=\"[2.0,3.0)\"");
        Bundle host = installHost("Import-Package", PACKAGE + ";version=\"[1.0,3.0)\"");

        host.start();

        assertEquals(Bundle.RESOLVED, fragment.getState());
        Class<?> marker = host.loadClass(Marker.class.getName());
        assertSame(high, packageAdmin.getBundle(marker));
    }

    @Test(timeout = 60000)
    public void hostGetsRequireBundleOfFragment() throws Exception {
        Bundle required = installRequired("1.0.0");
        assertTrue(packageAdmin.resolveBundles(new Bundle[] {required}));
        installFragment("f", "Require-Bundle", "r");
        Bundle host = installHost(null, null);

        host.start();

        Class<?> marker = host.loadClass(Marker.class.getName());
        assertSame(required, packageAdmin.getBundle(marker));
        RequiredBundle[] requiredBundles = packageAdmin.getRequiredBundles("r");
        assertNotNull(requiredBundles);
        assertEquals(1, requiredBundles.length);
        Bundle[] requiring = requiredBundles[0].getRequiringBundles();
        assertNotNull(requiring);
        assertTrue(Arrays.asList(requiring).contains(host));
    }

    @Test(timeout = 60000)
    public void fragmentWithConflictingRequireBundleDoesNotAttach() throws Exception {
        installRequired("1.0.0");
        installRequired("2.0.0");
        Bundle fragment = installFragment("f", "Require-Bundle", "r;bundle-version=\"[2.0,3.0]\"");
        Bundle host = installHost("Require-Bundle", "r;bundle-version=\"[1.0,1.9]\"");

        host.start();

        assertEquals(Bundle.INSTALLED, fragment.getState());
        assertNull(packageAdmin.getFragments(host));
    }

    @Test(timeout = 60000)
    public void fragmentThatFailsToAttachLeavesHostWithoutItsContent() throws Exception {
        startExporters();
        Bundle conflicting = installFragment("f1", "Import-Package", PACKAGE + ";version=\"2.0\"");
        Bundle other = installFragment("f2", null, null, new Class<?>[0]);
        Bundle host = installHost("Import-Package", PACKAGE + ";version=\"[1.0,2.0)\"");

        host.start();

        try {
            host.loadClass(FragmentMarker.class.getName());
            fail("The host loaded a class of the fragment that did not attach");
        } catch (ClassNotFoundException expected) {
            // The fragment is not attached to the host.
        }
        assertNull(host.getResource("f1.txt"));
        assertEquals(Bundle.INSTALLED, conflicting.getState());
        assertEquals(Bundle.RESOLVED, other.getState());
        assertArrayEquals(new Bundle[] {other}, packageAdmin.getFragments(host));
    }

    private void startExporters() throws Exception {
        Bundle low = installExporter("1.0.0");
        Bundle high = installExporter("2.0.0");
        low.start();
        high.start();
        assertEquals(1, low.getBundleId());
        assertEquals(2, high.getBundleId());
    }

    private Bundle installExporter(String version) throws Exception {
        Manifest manifest = manifest("exporter", version);
        manifest.getMainAttributes().putValue("Export-Package", PACKAGE + ";version=" + version);
        InputStream exporterJar = jar(manifest, Marker.class);

        return context.installBundle("test:exporter-" + version, exporterJar);
    }

    private Bundle installRequired(String version) throws Exception {
        Manifest manifest = manifest("r", version);
        manifest.getMainAttributes().putValue("Export-Package", PACKAGE + ";version=" + version);
        InputStream requiredJar = jar(manifest, Marker.class);

        return context.installBundle("test:r-" + version, requiredJar);
    }

    private Bundle installHost(String header, String value) throws Exception {
        Manifest manifest = manifest("h");
        if (header != null) {
            manifest.getMainAttributes().putValue(header, value);
        }
        InputStream hostJar = jar(manifest);

        return context.installBundle("test:h", hostJar);
    }

    private Bundle installFragment(String symbolicName, String header, String value)
            throws Exception {
        return installFragment(symbolicName, header, value, FragmentMarker.class);
    }

    private Bundle installFragment(
            String symbolicName, String header, String value, Class<?>... classes)
            throws Exception {
        Manifest manifest = manifest(symbolicName);
        manifest.getMainAttributes().putValue("Fragment-Host", "h");
        if (header != null) {
            manifest.getMainAttributes().putValue(header, value);
        }
        InputStream fragmentJar =
                jarWithEntries(
                        manifest,
                        Collections.singletonMap(symbolicName + ".txt", symbolicName),
                        classes);

        return context.installBundle("test:" + symbolicName, fragmentJar);
    }
}
