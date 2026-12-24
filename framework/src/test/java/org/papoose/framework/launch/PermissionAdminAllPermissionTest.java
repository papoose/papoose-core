// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.newFramework;
import static org.papoose.framework.launch.TestBundles.servicesConfiguration;
import static org.papoose.framework.launch.TestBundles.stopAndWait;

import com.acme.fixture.permission.CallRunner;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.AdminPermission;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.permissionadmin.PermissionAdmin;
import org.osgi.service.permissionadmin.PermissionInfo;
import org.papoose.core.PapooseConstants;

import java.io.InputStream;
import java.security.AllPermission;
import java.security.CodeSource;
import java.security.Permission;
import java.security.PermissionCollection;
import java.security.Permissions;
import java.security.Policy;
import java.security.ProtectionDomain;
import java.util.Map;
import java.util.PropertyPermission;
import java.util.concurrent.Callable;
import java.util.function.Function;

/**
 * Tests that the Permission Admin service requires {@link AllPermission} of bundle code that sets
 * the permissions of a location or the default permissions. The framework has a security manager
 * and the Permission Admin service.
 */
public class PermissionAdminAllPermissionTest {
    private static final PermissionInfo[] READ_A = {
        new PermissionInfo(PropertyPermission.class.getName(), "a", "read")
    };
    private static final PermissionInfo ALL_ADMIN =
            new PermissionInfo(AdminPermission.class.getName(), "*", "*");
    private static final PermissionInfo ALL =
            new PermissionInfo(AllPermission.class.getName(), null, null);

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Policy savedPolicy;
    private Framework framework;
    private BundleContext context;
    private PermissionAdmin permissionAdmin;

    @Before
    public void setUp() throws Exception {
        savedPolicy = Policy.getPolicy();
        Policy.setPolicy(new AllPermissionPolicy());

        Map<String, String> configuration = servicesConfiguration();
        configuration.put(Constants.FRAMEWORK_SECURITY, Constants.FRAMEWORK_SECURITY_OSGI);
        String services = configuration.get(PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES);
        configuration.put(
                PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES, services + ",permission-admin");
        configuration.put("permission-admin", "org.papoose.core.PermissionAdminImpl");
        configuration.put(
                PapooseConstants.PAPOOSE_FRAMEWORK_NAME,
                "org.papoose.permission.admin.all." + System.nanoTime());
        framework = newFramework(storage.getRoot(), configuration);
        framework.init();
        framework.start();

        context = framework.getBundleContext();
        ServiceReference permissionReference =
                context.getServiceReference(PermissionAdmin.class.getName());
        permissionAdmin = (PermissionAdmin) context.getService(permissionReference);
    }

    @After
    public void tearDown() throws Exception {
        try {
            stopAndWait(framework);
        } finally {
            System.setSecurityManager(null);
            Policy.setPolicy(savedPolicy);
        }
    }

    @Test(timeout = 60000)
    public void setPermissionsNeedsAllPermission() throws Exception {
        Function<Callable<?>, Exception> adminRunner = restrictedRunner("caller.admin", ALL_ADMIN);
        Function<Callable<?>, Exception> allRunner = restrictedRunner("caller.all", ALL);

        Exception adminException =
                adminRunner.apply(
                        () -> {
                            permissionAdmin.setPermissions("test:target", READ_A);
                            return null;
                        });

        assertTrue(adminException instanceof SecurityException);
        assertNull(permissionAdmin.getPermissions("test:target"));

        Exception allException =
                allRunner.apply(
                        () -> {
                            permissionAdmin.setPermissions("test:target", READ_A);
                            return null;
                        });

        assertNull(allException);
        assertArrayEquals(READ_A, permissionAdmin.getPermissions("test:target"));
    }

    @Test(timeout = 60000)
    public void setDefaultPermissionsNeedsAllPermission() throws Exception {
        Function<Callable<?>, Exception> adminRunner = restrictedRunner("caller.admin", ALL_ADMIN);
        Function<Callable<?>, Exception> allRunner = restrictedRunner("caller.all", ALL);

        Exception adminException =
                adminRunner.apply(
                        () -> {
                            permissionAdmin.setDefaultPermissions(READ_A);
                            return null;
                        });

        assertTrue(adminException instanceof SecurityException);
        assertNull(permissionAdmin.getDefaultPermissions());

        Exception allException =
                allRunner.apply(
                        () -> {
                            permissionAdmin.setDefaultPermissions(READ_A);
                            return null;
                        });

        assertNull(allException);
        assertArrayEquals(READ_A, permissionAdmin.getDefaultPermissions());
    }

    @Test(timeout = 60000)
    public void removalOfPermissionsNeedsAllPermission() throws Exception {
        Function<Callable<?>, Exception> runner = restrictedRunner("caller");
        permissionAdmin.setPermissions("test:target", READ_A);
        permissionAdmin.setDefaultPermissions(READ_A);

        Exception locationException =
                runner.apply(
                        () -> {
                            permissionAdmin.setPermissions("test:target", null);
                            return null;
                        });
        Exception defaultException =
                runner.apply(
                        () -> {
                            permissionAdmin.setDefaultPermissions(null);
                            return null;
                        });

        assertTrue(locationException instanceof SecurityException);
        assertTrue(defaultException instanceof SecurityException);
        assertArrayEquals(READ_A, permissionAdmin.getPermissions("test:target"));
        assertArrayEquals(READ_A, permissionAdmin.getDefaultPermissions());
    }

    /**
     * Installs a caller bundle that has the class {@link CallRunner}, loads the class and then
     * gives the caller bundle only the given permissions.
     *
     * @param symbolicName the symbolic name of the caller bundle
     * @param permissions the permissions of the caller bundle
     * @return the runner that runs a call with the permissions of the caller bundle
     */
    @SuppressWarnings("unchecked")
    private Function<Callable<?>, Exception> restrictedRunner(
            String symbolicName, PermissionInfo... permissions) throws Exception {
        InputStream bundleJar = jar(manifest(symbolicName), CallRunner.class);
        Bundle caller = context.installBundle("test:" + symbolicName, bundleJar);
        Class<?> runnerClass = caller.loadClass(CallRunner.class.getName());
        Function<Callable<?>, Exception> runner =
                (Function<Callable<?>, Exception>) runnerClass.newInstance();

        permissionAdmin.setPermissions(caller.getLocation(), permissions);

        return runner;
    }

    /** A policy that grants all permissions to all code. */
    private static final class AllPermissionPolicy extends Policy {
        @Override
        public PermissionCollection getPermissions(CodeSource codeSource) {
            Permissions permissions = new Permissions();
            permissions.add(new AllPermission());

            return permissions;
        }

        @Override
        public boolean implies(ProtectionDomain domain, Permission permission) {
            return true;
        }
    }
}
