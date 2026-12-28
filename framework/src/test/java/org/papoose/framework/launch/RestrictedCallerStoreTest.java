// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;
import org.osgi.service.permissionadmin.PermissionAdmin;
import org.osgi.service.permissionadmin.PermissionInfo;
import org.osgi.service.startlevel.StartLevel;
import org.papoose.core.FrameworkThreadPools;
import org.papoose.core.PapooseConstants;

import java.io.File;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.jar.Manifest;

/**
 * Tests store writes and bundle resolution that bundle code with only the permissions to manage
 * bundles starts. The framework has a file store, a security manager, the Start Level service and
 * the Permission Admin service.
 */
public class RestrictedCallerStoreTest {
    private static final String SHARED_PACKAGE = "com.acme.shared";
    private static final PermissionInfo[] CALLER_PERMISSIONS = {
        new PermissionInfo(AdminPermission.class.getName(), "*", "*")
    };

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
        frameworkName = "org.papoose.restricted.caller." + System.nanoTime();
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
            stopAndWait(framework);
        } finally {
            System.setSecurityManager(null);
            Policy.setPolicy(savedPolicy);
        }
    }

    @Test(timeout = 60000)
    public void setInitialBundleStartLevelSucceeds() throws Exception {
        Function<Callable<?>, Exception> runner = restrictedRunner();

        Exception exception =
                runner.apply(
                        () -> {
                            startLevel.setInitialBundleStartLevel(5);
                            return null;
                        });

        assertNull(exception);
        assertEquals(5, startLevel.getInitialBundleStartLevel());
    }

    @Test(timeout = 60000)
    public void setBundleStartLevelSucceeds() throws Exception {
        Bundle target = install("target");
        Function<Callable<?>, Exception> runner = restrictedRunner();

        Exception exception =
                runner.apply(
                        () -> {
                            startLevel.setBundleStartLevel(target, 7);
                            return null;
                        });

        assertNull(exception);
        assertEquals(7, startLevel.getBundleStartLevel(target));
    }

    @Test(timeout = 60000)
    public void updateSucceedsAndRemovesOldGeneration() throws Exception {
        Bundle target = install("target");
        InputStream update = jar(manifest("target"));
        Function<Callable<?>, Exception> runner = restrictedRunner();

        Exception exception =
                runner.apply(
                        () -> {
                            target.update(update);
                            return null;
                        });

        assertNull(exception);
        File oldGeneration =
                new File(
                        storage.getRoot(),
                        "papoose/bundles/" + target.getBundleId() + "/generations/0");
        assertFalse(oldGeneration.exists());
    }

    @Test(timeout = 60000)
    public void failedUpdateThrowsBundleExceptionAndRemovesNewGeneration() throws Exception {
        Bundle target = install("target");
        install("other");
        Manifest duplicate = manifest("other");
        InputStream update = jar(duplicate);
        Function<Callable<?>, Exception> runner = restrictedRunner();

        Exception exception =
                runner.apply(
                        () -> {
                            target.update(update);
                            return null;
                        });

        assertEquals(BundleException.class, exception.getClass());
        File generations =
                new File(
                        storage.getRoot(),
                        "papoose/bundles/" + target.getBundleId() + "/generations");
        assertTrue(new File(generations, "0").exists());
        assertFalse(new File(generations, "1").exists());
    }

    @Test(timeout = 60000)
    public void startResolvesBundle() throws Exception {
        Bundle target = install("target");
        Function<Callable<?>, Exception> runner = restrictedRunner();

        Exception exception =
                runner.apply(
                        () -> {
                            target.start();
                            return null;
                        });

        assertNull(exception);
        assertEquals(Bundle.ACTIVE, target.getState());
    }

    @Test(timeout = 60000)
    public void refreshRemovesStoreOfUninstalledBundle() throws Exception {
        Bundle exporter = install("exporter", Constants.EXPORT_PACKAGE, SHARED_PACKAGE);
        Bundle importer = install("importer", Constants.IMPORT_PACKAGE, SHARED_PACKAGE);
        exporter.start();
        importer.start();
        exporter.uninstall();
        File bundleStore = new File(storage.getRoot(), "papoose/bundles/" + exporter.getBundleId());
        assertTrue(bundleStore.exists());

        ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());
        PackageAdmin packageAdmin = (PackageAdmin) context.getService(reference);
        CountDownLatch refreshed = new CountDownLatch(1);
        context.addFrameworkListener(
                event -> {
                    if (event.getType() == FrameworkEvent.PACKAGES_REFRESHED) {
                        refreshed.countDown();
                    }
                });
        Function<Callable<?>, Exception> runner = restrictedRunner();
        FrameworkThreadPools.inheritCallerContext(frameworkName);

        Exception exception =
                runner.apply(
                        () -> {
                            packageAdmin.refreshPackages(new Bundle[] {exporter});
                            return null;
                        });

        assertNull(exception);
        assertTrue(refreshed.await(30, TimeUnit.SECONDS));
        assertFalse(bundleStore.exists());
    }

    /**
     * Installs a caller bundle that has the class {@link CallRunner}, loads the class and then
     * gives the caller bundle only {@link #CALLER_PERMISSIONS}.
     */
    @SuppressWarnings("unchecked")
    private Function<Callable<?>, Exception> restrictedRunner() throws Exception {
        InputStream bundleJar = jar(manifest("restricted.caller"), CallRunner.class);
        Bundle caller = context.installBundle("test:restricted.caller", bundleJar);
        Class<?> runnerClass = caller.loadClass(CallRunner.class.getName());
        Function<Callable<?>, Exception> runner =
                (Function<Callable<?>, Exception>) runnerClass.newInstance();

        permissionAdmin.setPermissions(caller.getLocation(), CALLER_PERMISSIONS);

        return runner;
    }

    private Bundle install(String symbolicName) throws Exception {
        InputStream bundleJar = jar(manifest(symbolicName));

        return context.installBundle("test:" + symbolicName, bundleJar);
    }

    private Bundle install(String symbolicName, String header, String value) throws Exception {
        Manifest manifest = manifest(symbolicName);
        manifest.getMainAttributes().putValue(header, value);
        InputStream bundleJar = jar(manifest);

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
