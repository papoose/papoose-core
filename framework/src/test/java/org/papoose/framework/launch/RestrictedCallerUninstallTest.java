// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.newFramework;
import static org.papoose.framework.launch.TestBundles.stopAndWait;

import com.acme.fixture.activator.RecordingActivator;
import com.acme.fixture.permission.BundleUninstaller;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.AdminPermission;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.PackagePermission;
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
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/**
 * Tests an uninstall that bundle code with only the permissions to manage bundles and to import the
 * framework package starts. The framework has a file store and a security manager.
 */
public class RestrictedCallerUninstallTest {
    private static final String SHARED_PACKAGE = "com.acme.shared";
    private static final PermissionInfo[] CALLER_PERMISSIONS = {
        new PermissionInfo(AdminPermission.class.getName(), "*", "*"),
        new PermissionInfo(PackagePermission.class.getName(), "org.osgi.framework", "import")
    };

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Policy savedPolicy;
    private Framework framework;
    private BundleContext context;
    private PermissionAdmin permissionAdmin;

    @Before
    public void setUp() throws Exception {
        savedPolicy = Policy.getPolicy();
        Policy.setPolicy(new AllPermissionPolicy());

        Map<String, String> configuration = new HashMap<>();
        configuration.put(Constants.FRAMEWORK_SECURITY, Constants.FRAMEWORK_SECURITY_OSGI);
        configuration.put(PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES, "permission-admin");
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
        try {
            stopAndWait(framework);
        } finally {
            System.setSecurityManager(null);
            Policy.setPolicy(savedPolicy);
        }
    }

    @Test(timeout = 60000)
    public void uninstallOfActiveBundleCallsActivatorStop() throws Exception {
        String symbolicName = "restricted.target";
        String stopped = RecordingActivator.STOPPED + symbolicName;
        System.clearProperty(stopped);
        Manifest manifest = manifest(symbolicName);
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue(Constants.BUNDLE_ACTIVATOR, RecordingActivator.class.getName());
        attributes.putValue(Constants.IMPORT_PACKAGE, "org.osgi.framework");
        InputStream bundleJar = jar(manifest, RecordingActivator.class);
        Bundle target = context.installBundle("test:" + symbolicName, bundleJar);
        target.start();
        Function<Bundle, Exception> uninstaller = restrictedUninstaller();

        Exception exception = uninstaller.apply(target);

        assertNull(exception);
        assertEquals(Bundle.UNINSTALLED, target.getState());
        assertEquals(Integer.toString(Bundle.ACTIVE), System.getProperty(stopped));
    }

    @Test(timeout = 60000)
    public void uninstallOfBundleWithUsedExportSucceeds() throws Exception {
        Bundle exporter = install("exporter", "Export-Package", SHARED_PACKAGE);
        Bundle importer = install("importer", "Import-Package", SHARED_PACKAGE);
        exporter.start();
        importer.start();
        Function<Bundle, Exception> uninstaller = restrictedUninstaller();

        Exception exception = uninstaller.apply(exporter);

        assertNull(exception);
        assertEquals(Bundle.UNINSTALLED, exporter.getState());
    }

    /**
     * Installs a caller bundle that has the class {@link BundleUninstaller}, loads the class and
     * then gives the caller bundle only {@link #CALLER_PERMISSIONS}.
     */
    @SuppressWarnings("unchecked")
    private Function<Bundle, Exception> restrictedUninstaller() throws Exception {
        Manifest manifest = manifest("restricted.caller");
        manifest.getMainAttributes().putValue(Constants.IMPORT_PACKAGE, "org.osgi.framework");
        InputStream bundleJar = jar(manifest, BundleUninstaller.class);
        Bundle caller = context.installBundle("test:restricted.caller", bundleJar);
        Class<?> uninstallerClass = caller.loadClass(BundleUninstaller.class.getName());
        Function<Bundle, Exception> uninstaller =
                (Function<Bundle, Exception>) uninstallerClass.newInstance();

        permissionAdmin.setPermissions(caller.getLocation(), CALLER_PERMISSIONS);

        return uninstaller;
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
