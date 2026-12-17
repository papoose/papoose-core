// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.legacyManifest;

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

import java.util.Dictionary;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/** Tests bundles whose manifest has no Bundle-ManifestVersion header. */
public class LegacyManifestTest {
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
    public void bundleWithOnlyManifestVersionInstallsAndStarts() throws Exception {
        Bundle bundle = context.installBundle("test:legacy", jar(legacyManifest()));

        bundle.start();

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertNull(bundle.getSymbolicName());
        assertEquals(1, bundle.getHeaders().size());
    }

    @Test(timeout = 60000)
    public void twoBundlesWithoutSymbolicNameInstall() throws Exception {
        Bundle first = context.installBundle("test:legacy1", jar(legacyManifest()));
        Bundle second = context.installBundle("test:legacy2", jar(legacyManifest()));

        assertNotSame(first, second);
        assertEquals(Bundle.INSTALLED, second.getState());
    }

    @Test(timeout = 60000)
    public void getBundlesBySymbolicNameSkipsBundleWithoutSymbolicName() throws Exception {
        context.installBundle("test:legacy", jar(legacyManifest()));
        ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());
        PackageAdmin packageAdmin = (PackageAdmin) context.getService(reference);

        Bundle[] bundles = packageAdmin.getBundles("x", null);

        assertNull(bundles);
    }

    @Test(timeout = 60000)
    public void legacyBundleWithExportAndImportInstallsAndStarts() throws Exception {
        Manifest manifest = legacyManifest();
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Bundle-Version", "Improper value");
        attributes.putValue("Bundle-UpdateLocation", "www.example.org");
        attributes.putValue("Export-Package", "a.b; version=\"0.0\", a.c");
        attributes.putValue("Import-Package", "org.osgi.framework;version=\"[1.0,2.0)\"");
        Bundle bundle = context.installBundle("test:legacy", jar(manifest));

        bundle.start();

        assertEquals(Bundle.ACTIVE, bundle.getState());
        Dictionary<?, ?> headers = bundle.getHeaders("");
        assertEquals("Improper value", headers.get("Bundle-Version"));
        assertEquals("a.b; version=\"0.0\", a.c", headers.get("Export-Package"));
    }
}
