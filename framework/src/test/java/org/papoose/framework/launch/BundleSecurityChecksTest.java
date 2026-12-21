// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.AdminPermission;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.launch.Framework;

import java.io.FilePermission;
import java.io.InputStream;
import java.security.AccessControlContext;
import java.security.AccessController;
import java.security.AllPermission;
import java.security.CodeSource;
import java.security.Permission;
import java.security.PermissionCollection;
import java.security.Permissions;
import java.security.Policy;
import java.security.PrivilegedExceptionAction;
import java.security.ProtectionDomain;
import java.util.Collections;
import java.util.Enumeration;
import java.util.jar.Manifest;

/** Tests the permission checks of bundle operations under a security manager. */
public class BundleSecurityChecksTest {
    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Policy savedPolicy;
    private Framework framework;
    private BundleContext context;

    @Before
    public void setUp() throws Exception {
        savedPolicy = Policy.getPolicy();
        Policy.setPolicy(new AllPermissionPolicy());
        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();
    }

    @After
    public void tearDown() throws Exception {
        System.setSecurityManager(null);
        Policy.setPolicy(savedPolicy);
        TestBundles.stopAndWait(framework);
    }

    @Test(timeout = 60000)
    public void loadClassNeedsOnlyClassPermission() throws Exception {
        InputStream bundleJar = jar(manifest("loaded"), Marker.class);
        Bundle bundle = context.installBundle("test:loaded", bundleJar);
        bundle.loadClass(Marker.class.getName());
        Assume.assumeTrue(installSecurityManager(new ClassOnlySecurityManager()));

        Class<?> type = bundle.loadClass(Marker.class.getName());

        assertNotNull(type);
    }

    @Test(timeout = 60000)
    public void installNeedsNoFilePermissionOfCaller() throws Exception {
        InputStream bundleJar = jar(manifest("installed"), Marker.class);
        ProtectionDomain caller = new ProtectionDomain(null, new NoFilePermissions());
        AccessControlContext callerContext =
                new AccessControlContext(new ProtectionDomain[] {caller});
        Assume.assumeTrue(installSecurityManager(new SecurityManager()));

        PrivilegedExceptionAction<Bundle> install =
                () -> context.installBundle("test:installed", bundleJar);
        Bundle bundle = AccessController.doPrivileged(install, callerContext);

        assertEquals(Bundle.INSTALLED, bundle.getState());
    }

    @Test(timeout = 60000)
    public void installOfBootClasspathExtensionNeedsExtensionLifecyclePermission()
            throws Exception {
        InputStream bundleJar = jar(extensionManifest("boot.extension", "bootclasspath"));
        int bundleCount = context.getBundles().length;
        ProtectionDomain caller = new ProtectionDomain(null, new NoExtensionLifecyclePermissions());
        AccessControlContext callerContext =
                new AccessControlContext(new ProtectionDomain[] {caller});
        Assume.assumeTrue(installSecurityManager(new SecurityManager()));

        PrivilegedExceptionAction<Bundle> install =
                () -> context.installBundle("test:boot.extension", bundleJar);
        try {
            AccessController.doPrivileged(install, callerContext);
            fail("install must throw a SecurityException without EXTENSIONLIFECYCLE");
        } catch (SecurityException expected) {
            assertEquals(bundleCount, context.getBundles().length);
        }
    }

    @Test(timeout = 60000)
    public void uninstallOfExtensionNeedsNoFilePermissionOfCaller() throws Exception {
        InputStream bundleJar = jar(extensionManifest("framework.extension", "framework"));
        ProtectionDomain caller = new ProtectionDomain(null, new NoFilePermissions());
        AccessControlContext callerContext =
                new AccessControlContext(new ProtectionDomain[] {caller});
        Assume.assumeTrue(installSecurityManager(new SecurityManager()));

        PrivilegedExceptionAction<Bundle> installAndUninstall =
                () -> {
                    Bundle extension = context.installBundle("test:framework.extension", bundleJar);
                    extension.uninstall();
                    return extension;
                };
        Bundle bundle = AccessController.doPrivileged(installAndUninstall, callerContext);

        assertEquals(Bundle.UNINSTALLED, bundle.getState());
    }

    /**
     * Creates the manifest of an extension bundle of the system bundle.
     *
     * @param symbolicName the value of the Bundle-SymbolicName header
     * @param extension the value of the extension directive
     * @return the manifest
     */
    private static Manifest extensionManifest(String symbolicName, String extension) {
        Manifest manifest = manifest(symbolicName);
        String fragmentHost = "system.bundle; extension:=" + extension;
        manifest.getMainAttributes().putValue("Fragment-Host", fragmentHost);

        return manifest;
    }

    /**
     * Installs a security manager.
     *
     * @param securityManager the security manager
     * @return {@code false} if the Java runtime does not let a program install a security manager
     */
    private static boolean installSecurityManager(SecurityManager securityManager) {
        try {
            System.setSecurityManager(securityManager);

            return true;
        } catch (UnsupportedOperationException e) {
            // The Java runtime does not let a program install a security manager.
            return false;
        }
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

    /** A permission collection that implies each permission, except a {@link FilePermission}. */
    private static final class NoFilePermissions extends PermissionCollection {
        private static final long serialVersionUID = 1L;

        @Override
        public void add(Permission permission) {
            throw new SecurityException("The collection is read-only");
        }

        @Override
        public boolean implies(Permission permission) {
            return !(permission instanceof FilePermission);
        }

        @Override
        public Enumeration<Permission> elements() {
            return Collections.emptyEnumeration();
        }
    }

    /**
     * A permission collection that implies each permission, except an {@link AdminPermission} with
     * the {@link AdminPermission#EXTENSIONLIFECYCLE} action.
     */
    private static final class NoExtensionLifecyclePermissions extends PermissionCollection {
        private static final long serialVersionUID = 1L;

        private final AdminPermission granted =
                new AdminPermission(
                        "*",
                        "class,execute,lifecycle,listener,metadata,resolve,resource,startlevel");

        @Override
        public void add(Permission permission) {
            throw new SecurityException("The collection is read-only");
        }

        @Override
        public boolean implies(Permission permission) {
            if (!(permission instanceof AdminPermission)) {
                return true;
            }

            return granted.implies(permission);
        }

        @Override
        public Enumeration<Permission> elements() {
            return Collections.emptyEnumeration();
        }
    }

    /**
     * A security manager that permits each operation, except an {@link AdminPermission} that {@link
     * AdminPermission#CLASS} for all bundles does not imply.
     */
    private static final class ClassOnlySecurityManager extends SecurityManager {
        private final AdminPermission granted = new AdminPermission("*", AdminPermission.CLASS);

        @Override
        public void checkPermission(Permission permission) {
            if (!(permission instanceof AdminPermission)) {
                return;
            }
            if (!granted.implies(permission)) {
                throw new SecurityException("Only the CLASS action is granted: " + permission);
            }
        }

        @Override
        public void checkPermission(Permission permission, Object context) {
            checkPermission(permission);
        }
    }
}
