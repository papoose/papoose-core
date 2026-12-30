// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Test;
import org.osgi.framework.Constants;
import org.osgi.framework.Version;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.mock.MockStore;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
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

    @Test
    public void getExportDescriptionsReturnsUnmodifiableList() throws Exception {
        SystemArchiveStore store = store(PapooseConstants.PAPOOSE_SERVICE_PACKAGE_ADMIN);

        try {
            store.getExportDescriptions().clear();
            fail("The list is modifiable");
        } catch (UnsupportedOperationException expected) {
            // The list is unmodifiable.
        }
    }

    @Test
    public void getAttributesReturnsCopy() throws Exception {
        SystemArchiveStore store = store(PapooseConstants.PAPOOSE_SERVICE_PACKAGE_ADMIN);

        store.getAttributes().putValue("X-Added", "value");

        assertNull(store.getAttributes().getValue("X-Added"));
    }

    @Test
    public void exportsExtraSystemPackages() throws Exception {
        Properties properties = new Properties();
        properties.setProperty(Constants.FRAMEWORK_SYSTEMPACKAGES, "org.acme.system");
        properties.setProperty(
                Constants.FRAMEWORK_SYSTEMPACKAGES_EXTRA,
                "org.acme.foo;version=1.2,org.acme.foo.impl");
        Papoose framework = new Papoose(new MockStore(), executor, properties);

        SystemArchiveStore store = new SystemArchiveStore(framework, new Version(1, 0, 0));

        Map<String, ExportDescription> descriptions = new HashMap<>();
        for (ExportDescription description : store.getExportDescriptions()) {
            for (String packageName : description.getPackageNames()) {
                descriptions.put(packageName, description);
            }
        }
        assertTrue(descriptions.containsKey("org.acme.system"));
        assertTrue(descriptions.containsKey("org.acme.foo.impl"));
        ExportDescription foo = descriptions.get("org.acme.foo");
        assertEquals(new Version(1, 2, 0), foo.getParameters().get("version"));
    }

    @Test
    public void exportsServiceHooksPackage() throws Exception {
        Papoose framework = new Papoose(new MockStore(), executor, new Properties());
        SystemArchiveStore store = new SystemArchiveStore(framework, new Version(1, 0, 0));

        ExportDescription hooks = null;
        for (ExportDescription description : store.getExportDescriptions()) {
            if (description.getPackageNames().contains("org.osgi.framework.hooks.service")) {
                hooks = description;
            }
        }
        assertTrue(hooks != null);
        assertEquals(new Version(1, 0, 0), hooks.getParameters().get("version"));
    }

    private Set<String> exportedPackages(String serviceProperty) throws Exception {
        SystemArchiveStore store = store(serviceProperty);

        Set<String> packages = new HashSet<>();
        for (ExportDescription description : store.getExportDescriptions()) {
            packages.addAll(description.getPackageNames());
        }
        return packages;
    }

    private SystemArchiveStore store(String serviceProperty) throws Exception {
        Properties properties = new Properties();
        properties.setProperty(serviceProperty, "true");
        Papoose framework = new Papoose(new MockStore(), executor, properties);

        return new SystemArchiveStore(framework, new Version(1, 0, 0));
    }
}
