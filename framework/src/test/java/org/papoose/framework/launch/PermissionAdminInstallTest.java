// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.newFramework;
import static org.papoose.framework.launch.TestBundles.stopAndWait;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.AdminPermission;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.permissionadmin.PermissionAdmin;
import org.osgi.service.permissionadmin.PermissionInfo;
import org.papoose.core.EarlyBundleListener;
import org.papoose.core.PapooseConstants;

import java.io.InputStream;
import java.security.Permission;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PropertyPermission;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Tests that a bundle has the permissions of the Permission Admin service before the first bundle
 * listener gets the event of its install or update.
 */
public class PermissionAdminInstallTest {
    private static final PermissionInfo[] READ_A = {
        new PermissionInfo(PropertyPermission.class.getName(), "a", "read")
    };

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private final List<String> seen = new CopyOnWriteArrayList<>();

    private Framework framework;
    private BundleContext context;
    private PermissionAdmin permissionAdmin;

    @Before
    public void setUp() throws Exception {
        Map<String, String> configuration = new HashMap<>();
        configuration.put(
                PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES, "early-listener,permission-admin");
        configuration.put("early-listener", EarlyBundleListener.class.getName());
        configuration.put("permission-admin", "org.papoose.core.PermissionAdminImpl");

        framework = newFramework(storage.getRoot(), configuration);
        framework.init();
        framework.start();

        context = framework.getBundleContext();
        ServiceReference reference = context.getServiceReference(PermissionAdmin.class.getName());
        permissionAdmin = (PermissionAdmin) context.getService(reference);
    }

    @After
    public void tearDown() throws Exception {
        EarlyBundleListener.setAction(event -> {});
        stopAndWait(framework);
    }

    @Test(timeout = 60000)
    public void installedBundleHasPermissionsOfItsLocationBeforeTheEvent() throws Exception {
        permissionAdmin.setPermissions("test:code", READ_A);
        recordPermissions(BundleEvent.INSTALLED);

        install();

        assertEquals(Collections.singletonList("a=true b=false"), seen);
    }

    @Test(timeout = 60000)
    public void installedBundleHasDefaultPermissionsBeforeTheEvent() throws Exception {
        permissionAdmin.setDefaultPermissions(READ_A);
        recordPermissions(BundleEvent.INSTALLED);

        install();

        assertEquals(Collections.singletonList("a=true b=false"), seen);
    }

    @Test(timeout = 60000)
    public void updatedBundleHasPermissionsOfItsLocationBeforeTheEvent() throws Exception {
        permissionAdmin.setPermissions("test:code", READ_A);
        Bundle bundle = install();
        recordPermissions(BundleEvent.UPDATED);

        InputStream update = jar(manifest("code"));
        bundle.update(update);

        assertEquals(Collections.singletonList("a=true b=false"), seen);
    }

    @Test(timeout = 60000)
    public void permissionsSetByAnEarlierListenerApplyToTheBundle() throws Exception {
        permissionAdmin.setDefaultPermissions(new PermissionInfo[0]);
        EarlyBundleListener.setAction(
                event -> {
                    if (event.getType() == BundleEvent.INSTALLED) {
                        permissionAdmin.setPermissions("test:code", READ_A);
                    }
                });

        Bundle bundle = install();

        assertEquals("a=true b=false", permissionsOf(bundle));
    }

    @Test(timeout = 60000)
    public void permissionsSetDuringTheInstallApplyBeforeTheEvent() throws Exception {
        permissionAdmin.setDefaultPermissions(new PermissionInfo[0]);
        recordPermissions(BundleEvent.INSTALLED);

        System.setSecurityManager(
                new SecurityManager() {
                    @Override
                    public void checkPermission(Permission permission) {
                        if (permission instanceof AdminPermission) {
                            permissionAdmin.setPermissions("test:code", READ_A);
                        }
                    }
                });
        try {
            install();
        } finally {
            System.setSecurityManager(null);
        }

        assertEquals(Collections.singletonList("a=true b=false"), seen);
    }

    private Bundle install() throws Exception {
        InputStream bundleJar = jar(manifest("code"));

        return context.installBundle("test:code", bundleJar);
    }

    private void recordPermissions(int type) {
        EarlyBundleListener.setAction(
                event -> {
                    if (event.getType() == type) {
                        String permissions = permissionsOf(event.getBundle());
                        seen.add(permissions);
                    }
                });
    }

    private static String permissionsOf(Bundle bundle) {
        boolean a = bundle.hasPermission(new PropertyPermission("a", "read"));
        boolean b = bundle.hasPermission(new PropertyPermission("b", "read"));

        return "a=" + a + " b=" + b;
    }
}
