// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.fragment.FragmentMarker;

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

import java.util.jar.Manifest;

/** Tests the fragment-attachment directive of the Bundle-SymbolicName header. */
public class FragmentAttachmentTest {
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
    public void neverHostResolvesWithoutInstalledFragment() throws Exception {
        installFragment();
        Bundle host = installHost("never");

        host.start();

        assertFragmentClassNotLoaded(host);
    }

    @Test(timeout = 60000)
    public void resolveOfFragmentWithResolvedResolveTimeHostReturnsFalse() throws Exception {
        assertFragmentDoesNotAttachToResolvedHost("resolve-time");
    }

    @Test(timeout = 60000)
    public void resolveOfFragmentWithResolvedNeverHostReturnsFalse() throws Exception {
        assertFragmentDoesNotAttachToResolvedHost("never");
    }

    private void assertFragmentDoesNotAttachToResolvedHost(String attachment) throws Exception {
        Bundle host = installHost(attachment);
        host.start();
        Bundle fragment = installFragment();

        boolean resolved = packageAdmin().resolveBundles(new Bundle[] {fragment});

        assertFalse(resolved);
        assertFragmentClassNotLoaded(host);
    }

    private Bundle installHost(String attachment) throws Exception {
        Manifest manifest = manifest("h;fragment-attachment:=\"" + attachment + "\"");

        return context.installBundle("test:host", jar(manifest));
    }

    private Bundle installFragment() throws Exception {
        Manifest manifest = manifest("org.papoose.test.fragment");
        manifest.getMainAttributes().putValue("Fragment-Host", "h");

        return context.installBundle("test:fragment", jar(manifest, FragmentMarker.class));
    }

    private PackageAdmin packageAdmin() {
        ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());

        return (PackageAdmin) context.getService(reference);
    }

    private static void assertFragmentClassNotLoaded(Bundle host) {
        try {
            host.loadClass(FragmentMarker.class.getName());
            fail("The host loaded a class of the fragment");
        } catch (ClassNotFoundException expected) {
            // The fragment is not attached to the host.
        }
    }
}
