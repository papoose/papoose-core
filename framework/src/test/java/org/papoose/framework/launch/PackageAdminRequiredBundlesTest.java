// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.legacyManifest;
import static org.papoose.framework.launch.TestBundles.manifest;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.Version;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;
import org.osgi.service.packageadmin.RequiredBundle;

import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

/** Tests the required bundle method of the package admin service. */
public class PackageAdminRequiredBundlesTest {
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
    public void getRequiredBundlesReturnsResolvedBundlesThatNoBundleRequires() throws Exception {
        ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());
        PackageAdmin packageAdmin = (PackageAdmin) context.getService(reference);
        InputStream oldJar = jar(manifest("r", "1.0.0"));
        Bundle oldBundle = context.installBundle("test:r-1.0", oldJar);
        InputStream newJar = jar(manifest("r", "1.1.0"));
        Bundle newBundle = context.installBundle("test:r-1.1", newJar);

        assertTrue(packageAdmin.resolveBundles(new Bundle[] {oldBundle, newBundle}));

        RequiredBundle[] requiredBundles = packageAdmin.getRequiredBundles("r");

        assertNotNull(requiredBundles);
        assertEquals(2, requiredBundles.length);
        Set<Version> versions = new HashSet<>();
        for (RequiredBundle requiredBundle : requiredBundles) {
            versions.add(requiredBundle.getVersion());
        }
        assertTrue(versions.contains(new Version("1.0.0")));
        assertTrue(versions.contains(new Version("1.1.0")));
    }

    @Test(timeout = 60000)
    public void getRequiredBundlesByNameSkipsResolvedBundleWithoutSymbolicName() throws Exception {
        ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());
        PackageAdmin packageAdmin = (PackageAdmin) context.getService(reference);
        InputStream legacyJar = jar(legacyManifest());
        Bundle legacyBundle = context.installBundle("test:legacy", legacyJar);
        InputStream namedJar = jar(manifest("r", "1.0.0"));
        Bundle namedBundle = context.installBundle("test:r-1.0", namedJar);

        assertTrue(packageAdmin.resolveBundles(new Bundle[] {legacyBundle, namedBundle}));

        RequiredBundle[] requiredBundles = packageAdmin.getRequiredBundles("r");

        assertNotNull(requiredBundles);
        assertEquals(1, requiredBundles.length);
        assertEquals("r", requiredBundles[0].getSymbolicName());
    }

    @Test(timeout = 60000)
    public void getRequiredBundlesForAllNamesSkipsResolvedBundleWithoutSymbolicName()
            throws Exception {
        ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());
        PackageAdmin packageAdmin = (PackageAdmin) context.getService(reference);
        InputStream legacyJar = jar(legacyManifest());
        Bundle legacyBundle = context.installBundle("test:legacy", legacyJar);

        assertTrue(packageAdmin.resolveBundles(new Bundle[] {legacyBundle}));

        RequiredBundle[] requiredBundles = packageAdmin.getRequiredBundles(null);

        if (requiredBundles != null) {
            for (RequiredBundle requiredBundle : requiredBundles) {
                assertNotNull(requiredBundle.getSymbolicName());
                assertTrue(requiredBundle.getBundle() != legacyBundle);
            }
        }
    }
}
