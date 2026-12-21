// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.newFramework;
import static org.papoose.framework.launch.TestBundles.stopAndWait;

import com.acme.fixture.Marker;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;

import java.util.Collections;
import java.util.Map;
import java.util.jar.Manifest;

/** Tests the {@code org.osgi.framework.system.packages.extra} property. */
public class SystemPackagesExtraTest {
    private static final String FIXTURE_PACKAGE = "com.acme.fixture";

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    @Test(timeout = 60000)
    public void launcherPackageIsSharedOnlyWhenExported() throws Exception {
        Framework framework = launch(Collections.emptyMap());
        try {
            Bundle bundle = installImporter(framework);
            try {
                bundle.start();
                fail("The import of a package that the system bundle does not export must fail");
            } catch (BundleException expected) {
                // The import cannot be resolved.
            }
        } finally {
            stopAndWait(framework);
        }

        Map<String, String> extra =
                Collections.singletonMap(Constants.FRAMEWORK_SYSTEMPACKAGES_EXTRA, FIXTURE_PACKAGE);
        framework = launch(extra);
        try {
            Bundle bundle = installImporter(framework);
            bundle.start();

            assertSame(Marker.class, bundle.loadClass(Marker.class.getName()));
        } finally {
            stopAndWait(framework);
        }
    }

    private Framework launch(Map<String, String> configuration) throws Exception {
        Framework framework = newFramework(storage.newFolder(), configuration);
        framework.init();
        framework.start();

        return framework;
    }

    private static Bundle installImporter(Framework framework) throws Exception {
        Manifest manifest = manifest("importer");
        manifest.getMainAttributes().putValue(Constants.IMPORT_PACKAGE, FIXTURE_PACKAGE);

        return framework.getBundleContext().installBundle("test:importer", jar(manifest));
    }
}
