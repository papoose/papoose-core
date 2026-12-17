// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.PackagePermission;
import org.papoose.core.BundleController;
import org.papoose.core.BundleGeneration;
import org.papoose.core.Papoose;
import org.papoose.core.mock.MockArchiveStore;
import org.papoose.core.mock.MockBundleStore;
import org.papoose.core.mock.MockStore;

import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Tests the package permission checks of the resolver. */
public class DefaultResolverPermissionTest {
    private static final String PACKAGE = "com.acme";

    private ExecutorService executorService;
    private Papoose framework;

    @Before
    public void setUp() {
        executorService =
                new ThreadPoolExecutor(1, 1, 60, TimeUnit.SECONDS, new PriorityBlockingQueue<>());
        framework = new Papoose(new MockStore(), executorService, new Properties());
    }

    @After
    public void tearDown() {
        executorService.shutdownNow();
    }

    @Test
    public void wireIsPermittedWhenImporterAndExporterHavePermission() {
        BundleGeneration importer = generation(1, PackagePermission.IMPORT);
        BundleGeneration exporter = generation(2, PackagePermission.EXPORTONLY);

        assertTrue(DefaultResolver.isPermitted(importer, PACKAGE, exporter));
    }

    @Test
    public void wireIsNotPermittedWithoutImportPermission() {
        BundleGeneration importer = generation(1, null);
        BundleGeneration exporter = generation(2, PackagePermission.EXPORTONLY);

        assertFalse(DefaultResolver.isPermitted(importer, PACKAGE, exporter));
    }

    @Test
    public void wireIsNotPermittedWithoutExportPermission() {
        BundleGeneration importer = generation(1, PackagePermission.IMPORT);
        BundleGeneration exporter = generation(2, null);

        assertFalse(DefaultResolver.isPermitted(importer, PACKAGE, exporter));
    }

    @Test
    public void javaPackageNeedsNoImportPermission() {
        BundleGeneration importer = generation(1, null);
        BundleGeneration exporter = generation(2, PackagePermission.EXPORTONLY);

        assertTrue(DefaultResolver.isPermitted(importer, "java.lang", exporter));
    }

    private BundleGeneration generation(long bundleId, String action) {
        BundleController controller =
                new BundleController(framework, new MockBundleStore(bundleId, "mock:" + bundleId));

        return new BundleGeneration(controller, new MockArchiveStore()) {
            @Override
            public boolean hasPermission(Object object) {
                return action != null
                        && new PackagePermission("*", action).implies((PackagePermission) object);
            }
        };
    }
}
