// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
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
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.permissionadmin.PermissionAdmin;
import org.osgi.service.permissionadmin.PermissionInfo;
import org.osgi.service.startlevel.StartLevel;
import org.papoose.core.FrameworkThreadPools;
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
import java.util.concurrent.Callable;
import java.util.function.Function;

/**
 * Tests the admin permissions that the Start Level service requires of bundle code that changes a
 * bundle start level, the active start level or the initial bundle start level. Also tests that the
 * framework stops after such a change. The framework has a security manager, the Start Level
 * service and the Permission Admin service.
 */
public class StartLevelPermissionTest {
    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private String frameworkName;
    private Policy savedPolicy;
    private Framework framework;
    private BundleContext context;
    private PermissionAdmin permissionAdmin;
    private StartLevel startLevel;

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
        frameworkName = "org.papoose.start.level.permission." + System.nanoTime();
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_NAME, frameworkName);
        framework = newFramework(storage.getRoot(), configuration);
        framework.init();
        framework.start();

        context = framework.getBundleContext();
        ServiceReference permissionReference =
                context.getServiceReference(PermissionAdmin.class.getName());
        permissionAdmin = (PermissionAdmin) context.getService(permissionReference);
        ServiceReference startLevelReference =
                context.getServiceReference(StartLevel.class.getName());
        startLevel = (StartLevel) context.getService(startLevelReference);
    }

    @After
    public void tearDown() throws Exception {
        try {
            FrameworkEvent event = stopAndWait(framework);

            assertEquals(FrameworkEvent.STOPPED, event.getType());
        } finally {
            System.setSecurityManager(null);
            Policy.setPolicy(savedPolicy);
        }
    }

    @Test(timeout = 60000)
    public void setBundleStartLevelWithoutExecuteThrowsSecurityException() throws Exception {
        Bundle target = install("target");
        int before = startLevel.getBundleStartLevel(target);
        Function<Callable<?>, Exception> runner =
                restrictedRunner("caller", adminPermission("*", AdminPermission.STARTLEVEL));

        Exception exception =
                runner.apply(
                        () -> {
                            startLevel.setBundleStartLevel(target, 7);
                            return null;
                        });

        assertTrue(exception instanceof SecurityException);
        assertEquals(before, startLevel.getBundleStartLevel(target));
    }

    @Test(timeout = 60000)
    public void setBundleStartLevelNeedsExecuteForThatBundle() throws Exception {
        Bundle target = install("target");
        Bundle other = install("other");
        int otherBefore = startLevel.getBundleStartLevel(other);
        String filter = "(id=" + target.getBundleId() + ")";
        Function<Callable<?>, Exception> runner =
                restrictedRunner("caller", adminPermission(filter, AdminPermission.EXECUTE));

        Exception targetException =
                runner.apply(
                        () -> {
                            startLevel.setBundleStartLevel(target, 7);
                            return null;
                        });
        Exception otherException =
                runner.apply(
                        () -> {
                            startLevel.setBundleStartLevel(other, 7);
                            return null;
                        });

        assertNull(targetException);
        assertEquals(7, startLevel.getBundleStartLevel(target));
        assertTrue(otherException instanceof SecurityException);
        assertEquals(otherBefore, startLevel.getBundleStartLevel(other));
    }

    @Test(timeout = 60000)
    public void setStartLevelWithoutStartlevelThrowsSecurityException() throws Exception {
        int activeLevel = startLevel.getStartLevel();
        Function<Callable<?>, Exception> runner =
                restrictedRunner("caller", adminPermission("*", AdminPermission.EXECUTE));

        Exception exception =
                runner.apply(
                        () -> {
                            startLevel.setStartLevel(activeLevel);
                            return null;
                        });

        assertTrue(exception instanceof SecurityException);
    }

    @Test(timeout = 60000)
    public void setStartLevelNeedsStartlevelForSystemBundle() throws Exception {
        Bundle target = install("target");
        int activeLevel = startLevel.getStartLevel();
        String targetFilter = "(id=" + target.getBundleId() + ")";
        Function<Callable<?>, Exception> systemRunner =
                restrictedRunner(
                        "caller.system", adminPermission("(id=0)", AdminPermission.STARTLEVEL));
        Function<Callable<?>, Exception> targetRunner =
                restrictedRunner(
                        "caller.target", adminPermission(targetFilter, AdminPermission.STARTLEVEL));

        Exception systemException =
                systemRunner.apply(
                        () -> {
                            startLevel.setStartLevel(activeLevel);
                            return null;
                        });
        Exception targetException =
                targetRunner.apply(
                        () -> {
                            startLevel.setStartLevel(activeLevel);
                            return null;
                        });

        assertNull(systemException);
        assertTrue(targetException instanceof SecurityException);
    }

    @Test(timeout = 60000)
    public void setInitialBundleStartLevelWithoutStartlevelThrowsSecurityException()
            throws Exception {
        int before = startLevel.getInitialBundleStartLevel();
        Function<Callable<?>, Exception> runner =
                restrictedRunner("caller", adminPermission("*", AdminPermission.EXECUTE));

        Exception exception =
                runner.apply(
                        () -> {
                            startLevel.setInitialBundleStartLevel(7);
                            return null;
                        });

        assertTrue(exception instanceof SecurityException);
        assertEquals(before, startLevel.getInitialBundleStartLevel());
    }

    @Test(timeout = 60000)
    public void setInitialBundleStartLevelNeedsStartlevelForSystemBundle() throws Exception {
        Bundle target = install("target");
        String targetFilter = "(id=" + target.getBundleId() + ")";
        Function<Callable<?>, Exception> systemRunner =
                restrictedRunner(
                        "caller.system", adminPermission("(id=0)", AdminPermission.STARTLEVEL));
        Function<Callable<?>, Exception> targetRunner =
                restrictedRunner(
                        "caller.target", adminPermission(targetFilter, AdminPermission.STARTLEVEL));

        Exception systemException =
                systemRunner.apply(
                        () -> {
                            startLevel.setInitialBundleStartLevel(7);
                            return null;
                        });
        Exception targetException =
                targetRunner.apply(
                        () -> {
                            startLevel.setInitialBundleStartLevel(9);
                            return null;
                        });

        assertNull(systemException);
        assertTrue(targetException instanceof SecurityException);
        assertEquals(7, startLevel.getInitialBundleStartLevel());
    }

    @Test(timeout = 60000)
    public void frameworkStopsOnPoolThreadThatRestrictedCallerStarted() throws Exception {
        int activeLevel = startLevel.getStartLevel();
        Function<Callable<?>, Exception> runner =
                restrictedRunner("caller", adminPermission("(id=0)", AdminPermission.STARTLEVEL));
        FrameworkThreadPools.awaitEmpty(frameworkName);

        Exception exception =
                runner.apply(
                        () -> {
                            startLevel.setStartLevel(activeLevel);
                            return null;
                        });
        FrameworkEvent event = stopAndWait(framework);

        assertNull(exception);
        assertEquals(FrameworkEvent.STOPPED, event.getType());
    }

    private static PermissionInfo adminPermission(String filter, String actions) {
        return new PermissionInfo(AdminPermission.class.getName(), filter, actions);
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

    private Bundle install(String symbolicName) throws Exception {
        InputStream bundleJar = jar(manifest(symbolicName));

        return context.installBundle("test:" + symbolicName, bundleJar);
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
