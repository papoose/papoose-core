// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;
import org.osgi.framework.Version;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.mock.MockStore;

import java.util.HashSet;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/** Tests the package exports of {@link SystemArchiveStore}. */
public class SystemArchiveStoreTest {
    private static final String PERMISSION_ADMIN = "org.osgi.service.permissionadmin";

    private final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1);

    @After
    public void shutdownExecutor() {
        executor.shutdownNow();
    }

    @Test
    public void permissionAdminPropertyExportsPermissionAdminPackage() throws Exception {
        Set<String> packages = exportedPackages(PapooseConstants.PAPOOSE_SERVICE_PERM_ADMIN);

        assertTrue(packages.contains(PERMISSION_ADMIN));
    }

    @Test
    public void packageAdminPropertyDoesNotExportPermissionAdminPackage() throws Exception {
        Set<String> packages = exportedPackages(PapooseConstants.PAPOOSE_SERVICE_PACKAGE_ADMIN);

        assertFalse(packages.contains(PERMISSION_ADMIN));
    }

    private Set<String> exportedPackages(String serviceProperty) throws Exception {
        Properties properties = new Properties();
        properties.setProperty(serviceProperty, "true");
        Papoose framework = new Papoose(new MockStore(), executor, properties);

        SystemArchiveStore store = new SystemArchiveStore(framework, new Version(1, 0, 0));

        Set<String> packages = new HashSet<>();
        for (ExportDescription description : store.getExportDescriptions()) {
            packages.addAll(description.getPackageNames());
        }
        return packages;
    }
}
