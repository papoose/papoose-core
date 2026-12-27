// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;

import java.io.InputStream;
import java.net.URL;
import java.util.jar.Manifest;

/** Tests the update of a fragment that is attached to a host. */
public class FragmentUpdateTest {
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
    public void hostKeepsContentOfUpdatedFragment() throws Exception {
        Bundle fragment = installFragment();
        Bundle host = installHost();
        host.start();
        assertEquals(Bundle.RESOLVED, fragment.getState());

        fragment.update(fragmentJar("new.txt", "new"));

        URL old = host.getResource("old.txt");
        assertNotNull(old);
        assertEquals("old", read(old));
    }

    @Test(timeout = 60000)
    public void newContentOfUpdatedFragmentAttachesOnlyAfterHostRefresh() throws Exception {
        Bundle fragment = installFragment();
        Bundle host = installHost();
        host.start();
        assertEquals(Bundle.RESOLVED, fragment.getState());

        fragment.update(fragmentJar("new.txt", "new"));

        assertNull(host.getResource("new.txt"));
        assertEquals(Bundle.INSTALLED, fragment.getState());
        assertFalse(packageAdmin.resolveBundles(new Bundle[] {fragment}));

        assertTrue(refreshAndWait(context, packageAdmin, new Bundle[] {host}));

        assertNotNull(host.getResource("new.txt"));
        assertNull(host.getResource("old.txt"));
        assertEquals(Bundle.RESOLVED, fragment.getState());
    }

    private Bundle installHost() throws Exception {
        InputStream hostJar = jar(manifest("h"));

        return context.installBundle("test:h", hostJar);
    }

    private Bundle installFragment() throws Exception {
        InputStream fragmentJar = fragmentJar("old.txt", "old");

        return context.installBundle("test:f", fragmentJar);
    }

    private static InputStream fragmentJar(String path, String text) throws Exception {
        Manifest manifest = manifest("f");
        manifest.getMainAttributes().putValue("Fragment-Host", "h");

        return jarWithEntry(manifest, path, text);
    }
}
