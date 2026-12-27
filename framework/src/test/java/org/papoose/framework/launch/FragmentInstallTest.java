// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.launch.Framework;

import java.io.InputStream;
import java.util.jar.Manifest;

/** Tests the checks of the install of a fragment bundle. */
public class FragmentInstallTest {
    private static final String LOCATION = "test:f";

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
    public void frameworkExtensionOfOtherBundleIsRejected() throws Exception {
        Manifest manifest = manifest("f");
        manifest.getMainAttributes().putValue("Fragment-Host", "other;extension:=framework");

        assertInstallFails(manifest);
    }

    @Test(timeout = 60000)
    public void fragmentWithBundleActivatorIsRejected() throws Exception {
        Manifest manifest = manifest("f");
        manifest.getMainAttributes().putValue("Fragment-Host", "h");
        manifest.getMainAttributes().putValue("Bundle-Activator", "com.acme.Activator");

        assertInstallFails(manifest);
    }

    private void assertInstallFails(Manifest manifest) throws Exception {
        InputStream bundleJar = jar(manifest);

        try {
            context.installBundle(LOCATION, bundleJar);
            fail("The framework installed the bundle");
        } catch (BundleException expected) {
            // The framework rejects the bundle.
        }

        Bundle installed = findBundle();
        assertNull(installed);
    }

    private Bundle findBundle() {
        for (Bundle bundle : context.getBundles()) {
            if (LOCATION.equals(bundle.getLocation())) {
                return bundle;
            }
        }

        return null;
    }
}
