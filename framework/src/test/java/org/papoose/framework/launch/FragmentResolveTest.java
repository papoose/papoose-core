// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.jarWithEntry;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.packageAdmin;
import static org.papoose.framework.launch.TestBundles.read;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;

import java.io.InputStream;
import java.net.URL;
import java.util.List;
import java.util.jar.Manifest;

/** Tests the resolution of fragments when their host resolves. */
public class FragmentResolveTest {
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
    public void hostGetsOnlyHighestVersionOfFragmentsWithSameName() throws Exception {
        Bundle low = installFragment("f", "1.0.0", "h", "marker.txt", "1.0");
        Bundle high = installFragment("f", "2.0.0", "h", "marker.txt", "2.0");
        Bundle host = installHost("h");

        host.start();

        assertArrayEquals(new Bundle[] {high}, packageAdmin.getFragments(host));
        assertEquals(Bundle.INSTALLED, low.getState());
        URL marker = host.getResource("marker.txt");
        assertEquals("2.0", read(marker));
    }

    @Test(timeout = 60000)
    public void attachedFragmentIsResolved() throws Exception {
        Bundle fragment = installFragment("f", "1.0.0", "h", "f.txt", "f");
        Bundle host = installHost("h");
        BundleEventLog log = BundleEventLog.record(context);

        host.start();

        assertEquals(Bundle.RESOLVED, fragment.getState());
        List<String> events = log.get();
        assertTrue(events.toString(), events.contains("RESOLVED f"));
        assertTrue(events.toString(), events.contains("RESOLVED h"));
    }

    @Test(timeout = 60000)
    public void fragmentOfFragmentStaysInstalled() throws Exception {
        Bundle first = installFragment("f1", "1.0.0", "h", "f1.txt", "f1");
        Bundle second = installFragment("f2", "1.0.0", "f1", "f2.txt", "f2");
        Bundle host = installHost("h");

        host.start();

        assertEquals(Bundle.RESOLVED, first.getState());
        assertEquals(Bundle.INSTALLED, second.getState());
    }

    @Test(timeout = 60000)
    public void fragmentInstalledAfterHostResolvedStaysInstalled() throws Exception {
        Bundle first = installFragment("f1", "1.0.0", "h", "f1.txt", "f1");
        Bundle host = installHost("h");
        host.start();
        Bundle second = installFragment("f2", "1.0.0", "h", "f2.txt", "f2");

        boolean resolved = packageAdmin.resolveBundles(new Bundle[] {second});

        assertFalse(resolved);
        assertEquals(Bundle.RESOLVED, first.getState());
        assertEquals(Bundle.INSTALLED, second.getState());
    }

    private Bundle installHost(String symbolicName) throws Exception {
        Manifest manifest = manifest(symbolicName);
        InputStream hostJar = jar(manifest);

        return context.installBundle("test:" + symbolicName, hostJar);
    }

    private Bundle installFragment(
            String symbolicName, String version, String hostName, String path, String text)
            throws Exception {
        Manifest manifest = manifest(symbolicName, version);
        manifest.getMainAttributes().putValue("Fragment-Host", hostName);
        InputStream fragmentJar = jarWithEntry(manifest, path, text);

        return context.installBundle("test:" + symbolicName + "-" + version, fragmentJar);
    }
}
