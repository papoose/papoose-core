// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.jarWithEntry;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.packageAdmin;
import static org.papoose.framework.launch.TestBundles.read;
import static org.papoose.framework.launch.TestBundles.refreshAndWait;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;

import java.io.InputStream;
import java.net.URL;
import java.util.Arrays;
import java.util.HashSet;
import java.util.jar.Manifest;

/** Tests the fragment and host methods of the package admin service. */
public class PackageAdminFragmentsTest {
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
    public void getHostsOfUnattachedFragmentReturnsNull() throws Exception {
        ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());
        PackageAdmin packageAdmin = (PackageAdmin) context.getService(reference);
        Manifest manifest = manifest("fragment");
        manifest.getMainAttributes().putValue("Fragment-Host", "h");
        InputStream fragmentJar = jar(manifest);
        Bundle fragment = context.installBundle("test:fragment", fragmentJar);

        assertNull(packageAdmin.getHosts(fragment));
    }

    @Test(timeout = 60000)
    public void getHostsOfUpdatedFragmentReturnsNoHostOfOldVersion() throws Exception {
        PackageAdmin packageAdmin = packageAdmin(context);
        Bundle fragment = installFragment("old.txt", "old");
        Bundle host = installHost("h", "1.0.0");
        host.start();
        assertEquals(Bundle.RESOLVED, fragment.getState());

        fragment.update(fragmentJar("new.txt", "new"));

        URL old = host.getResource("old.txt");
        assertNotNull(old);
        assertEquals("old", read(old));
        assertNull(packageAdmin.getHosts(fragment));
        assertArrayEquals(new Bundle[] {fragment}, packageAdmin.getFragments(host));
    }

    @Test(timeout = 60000)
    public void getHostsReturnsEachHostOfFragment() throws Exception {
        PackageAdmin packageAdmin = packageAdmin(context);
        Bundle fragment = installFragment("f.txt", "f");
        Bundle first = installHost("h", "1.0.0");
        Bundle second = installHost("h", "2.0.0");

        first.start();
        second.start();

        Bundle[] hosts = packageAdmin.getHosts(fragment);
        assertNotNull(hosts);
        assertEquals(
                new HashSet<>(Arrays.asList(first, second)), new HashSet<>(Arrays.asList(hosts)));
        assertNotNull(first.getResource("f.txt"));
        assertNotNull(second.getResource("f.txt"));
    }

    @Test(timeout = 60000)
    public void getHostsOfUpdatedFragmentReturnsHostAfterRefresh() throws Exception {
        PackageAdmin packageAdmin = packageAdmin(context);
        Bundle fragment = installFragment("old.txt", "old");
        Bundle host = installHost("h", "1.0.0");
        host.start();
        fragment.update(fragmentJar("new.txt", "new"));

        assertTrue(refreshAndWait(context, packageAdmin, new Bundle[] {host}));

        assertArrayEquals(new Bundle[] {host}, packageAdmin.getHosts(fragment));
        assertEquals(Bundle.RESOLVED, fragment.getState());
    }

    private Bundle installHost(String symbolicName, String version) throws Exception {
        InputStream hostJar = jar(manifest(symbolicName, version));

        return context.installBundle("test:" + symbolicName + "-" + version, hostJar);
    }

    private Bundle installFragment(String path, String text) throws Exception {
        InputStream fragmentJar = fragmentJar(path, text);

        return context.installBundle("test:f", fragmentJar);
    }

    private static InputStream fragmentJar(String path, String text) throws Exception {
        Manifest manifest = manifest("f");
        manifest.getMainAttributes().putValue("Fragment-Host", "h");

        return jarWithEntry(manifest, path, text);
    }
}
