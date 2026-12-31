// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.launch.Framework;

import java.io.InputStream;
import java.util.jar.Manifest;

/** Tests the install of a bundle that imports or exports a {@code java.*} package. */
public class JavaPackageDeclarationTest {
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
    public void installOfBundleThatImportsJavaPackageFails() throws Exception {
        assertInstallFails("Import-Package", "java.lang");
    }

    @Test(timeout = 60000)
    public void installOfBundleThatExportsJavaPackageFails() throws Exception {
        assertInstallFails("Export-Package", "java.lang");
    }

    private void assertInstallFails(String header, String value) throws Exception {
        Manifest bundleManifest = manifest("java.user");
        bundleManifest.getMainAttributes().putValue(header, value);
        InputStream bundleJar = jar(bundleManifest);
        int count = context.getBundles().length;

        try {
            context.installBundle("test:java.user", bundleJar);
            fail("The install of a bundle with " + header + ": " + value + " did not throw");
        } catch (BundleException expected) {
            assertEquals(count, context.getBundles().length);
        }
    }
}
