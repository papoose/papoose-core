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
import org.osgi.framework.BundleEvent;
import org.osgi.framework.BundleListener;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.SynchronousBundleListener;
import org.osgi.framework.launch.Framework;
import org.osgi.service.permissionadmin.PermissionAdmin;
import org.osgi.service.permissionadmin.PermissionInfo;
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
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * Tests the admin permission that bundle code requires to add or remove a synchronous bundle
 * listener. The framework has a security manager and the Permission Admin service.
 */
public class SynchronousBundleListenerPermissionTest {
    private static final String ALL_BUT_LISTENER =
            AdminPermission.CLASS
                    + ","
                    + AdminPermission.EXECUTE
                    + ","
                    + AdminPermission.EXTENSIONLIFECYCLE
                    + ","
                    + AdminPermission.LIFECYCLE
                    + ","
                    + AdminPermission.METADATA
                    + ","
                    + AdminPermission.RESOLVE
                    + ","
                    + AdminPermission.RESOURCE
                    + ","
                    + AdminPermission.STARTLEVEL
                    + ","
                    + AdminPermission.CONTEXT;

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private final List<BundleEvent> events = new CopyOnWriteArrayList<>();
    private final SynchronousBundleListener syncListener = events::add;
    private final BundleListener plainListener = event -> {};

    private Policy savedPolicy;
    private String frameworkName;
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
        frameworkName = "org.papoose.sync.listener.permission." + System.nanoTime();
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_NAME, frameworkName);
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
    public void addSynchronousBundleListenerWithoutListenerThrowsSecurityException()
            throws Exception {
        BundleContext targetContext = startedContext("target");
        Function<Callable<?>, Exception> runner =
                restrictedRunner("caller", adminPermission("*", ALL_BUT_LISTENER));

        Exception syncException =
                runner.apply(
                        () -> {
                            targetContext.addBundleListener(syncListener);
                            return null;
                        });
        install("installed");
        Exception plainException =
                runner.apply(
                        () -> {
                            targetContext.addBundleListener(plainListener);
                            return null;
                        });

        assertTrue(syncException instanceof SecurityException);
        assertTrue(events.isEmpty());
        assertNull(plainException);
    }

    @Test(timeout = 60000)
    public void addSynchronousBundleListenerNeedsListenerForContextBundle() throws Exception {
        BundleContext targetContext = startedContext("target");
        BundleContext otherContext = startedContext("other");
        String filter = "(id=" + targetContext.getBundle().getBundleId() + ")";
        Function<Callable<?>, Exception> runner =
                restrictedRunner("caller", adminPermission(filter, AdminPermission.LISTENER));

        Exception targetException =
                runner.apply(
                        () -> {
                            targetContext.addBundleListener(syncListener);
                            return null;
                        });
        Bundle installed = install("installed");
        Exception otherException =
                runner.apply(
                        () -> {
                            otherContext.addBundleListener(syncListener);
                            return null;
                        });

        assertNull(targetException);
        assertEquals(1, events.size());
        assertEquals(BundleEvent.INSTALLED, events.get(0).getType());
        assertEquals(installed, events.get(0).getBundle());
        assertTrue(otherException instanceof SecurityException);
    }

    @Test(timeout = 60000)
    public void removeSynchronousBundleListenerWithoutListenerThrowsSecurityException()
            throws Exception {
        BundleContext targetContext = startedContext("target");
        targetContext.addBundleListener(syncListener);
        targetContext.addBundleListener(plainListener);
        Function<Callable<?>, Exception> runner =
                restrictedRunner("caller", adminPermission("*", ALL_BUT_LISTENER));
        events.clear();

        Exception syncException =
                runner.apply(
                        () -> {
                            targetContext.removeBundleListener(syncListener);
                            return null;
                        });
        Bundle installed = install("installed");
        Exception plainException =
                runner.apply(
                        () -> {
                            targetContext.removeBundleListener(plainListener);
                            return null;
                        });

        assertTrue(syncException instanceof SecurityException);
        assertEquals(1, events.size());
        assertEquals(BundleEvent.INSTALLED, events.get(0).getType());
        assertEquals(installed, events.get(0).getBundle());
        assertNull(plainException);
    }

    @Test(timeout = 60000)
    public void removeSynchronousBundleListenerNeedsListenerForContextBundle() throws Exception {
        BundleContext targetContext = startedContext("target");
        BundleContext otherContext = startedContext("other");
        targetContext.addBundleListener(syncListener);
        otherContext.addBundleListener(syncListener);
        String filter = "(id=" + targetContext.getBundle().getBundleId() + ")";
        Function<Callable<?>, Exception> runner =
                restrictedRunner("caller", adminPermission(filter, AdminPermission.LISTENER));
        events.clear();

        Exception targetException =
                runner.apply(
                        () -> {
                            targetContext.removeBundleListener(syncListener);
                            return null;
                        });
        Exception otherException =
                runner.apply(
                        () -> {
                            otherContext.removeBundleListener(syncListener);
                            return null;
                        });
        Bundle installed = install("installed");

        assertNull(targetException);
        assertTrue(otherException instanceof SecurityException);
        assertEquals(1, events.size());
        assertEquals(BundleEvent.INSTALLED, events.get(0).getType());
        assertEquals(installed, events.get(0).getBundle());
    }

    @Test(timeout = 60000)
    public void systemBundleStopFromCallerWithoutListenerStopsFramework() throws Exception {
        Bundle systemBundle = context.getBundle(0);
        Function<Callable<?>, Exception> runner =
                restrictedRunner("caller", adminPermission("*", ALL_BUT_LISTENER));
        FrameworkThreadPools.inheritCallerContext(frameworkName);

        Exception exception =
                runner.apply(
                        () -> {
                            systemBundle.stop();
                            return null;
                        });
        FrameworkEvent event = framework.waitForStop(10000);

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

    private BundleContext startedContext(String symbolicName) throws Exception {
        Bundle bundle = install(symbolicName);

        bundle.start();

        return bundle.getBundleContext();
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
