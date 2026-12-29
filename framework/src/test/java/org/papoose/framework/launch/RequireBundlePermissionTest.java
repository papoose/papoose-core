// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.jarWithEntries;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.newFramework;
import static org.papoose.framework.launch.TestBundles.packageAdmin;
import static org.papoose.framework.launch.TestBundles.servicesConfiguration;
import static org.papoose.framework.launch.TestBundles.stopAndWait;

import com.acme.fixture.Marker;
import com.acme.fixture.fragment.FragmentMarker;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.PackagePermission;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;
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
import java.util.Collections;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/**
 * Tests the {@code REQUIRE} and {@code PROVIDE} bundle permissions of a {@code Require-Bundle}
 * entry. The bundles set their permissions in {@code OSGI-INF/permissions.perm}. A security manager
 * is installed, and the policy grants all permissions.
 */
public class RequireBundlePermissionTest {
    private static final String PERMISSIONS = "OSGI-INF/permissions.perm";

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Policy savedPolicy;
    private Framework framework;
    private BundleContext context;
    private PackageAdmin packageAdmin;

    @Before
    public void setUp() throws Exception {
        savedPolicy = Policy.getPolicy();
        Policy.setPolicy(new AllPermissionPolicy());
        Map<String, String> properties = servicesConfiguration();
        properties.put(Constants.FRAMEWORK_SECURITY, Constants.FRAMEWORK_SECURITY_OSGI);
        properties.put(
                PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES,
                "start-level,package-admin,permission-admin");
        properties.put("permission-admin", "org.papoose.core.PermissionAdminImpl");

        framework = newFramework(storage.getRoot(), properties);
        framework.start();
        context = framework.getBundleContext();
        packageAdmin = packageAdmin(context);
    }

    @After
    public void tearDown() throws Exception {
        try {
            if (framework != null) {
                stopAndWait(framework);
            }
        } finally {
            System.setSecurityManager(null);
            Policy.setPolicy(savedPolicy);
        }
    }

    @Test(timeout = 60000)
    public void requiringBundleWithoutRequirePermissionDoesNotResolve() throws Exception {
        Bundle required = installRequired(null);
        required.start();
        Bundle requirer =
                installRequirer("r", "(org.osgi.framework.PackagePermission \"*\" \"import\")");

        assertStartFails(requirer);

        assertEquals(Bundle.INSTALLED, requirer.getState());
    }

    @Test(timeout = 60000)
    public void optionalRequireWithoutRequirePermissionGetsNoWire() throws Exception {
        Bundle required = installRequired(null);
        required.start();
        Bundle requirer =
                installRequirer(
                        "r;resolution:=optional",
                        "(org.osgi.framework.PackagePermission \"*\" \"import\")");

        requirer.start();

        try {
            requirer.loadClass(Marker.class.getName());
            fail("Loaded a class of a bundle that the requirer has no permission to require");
        } catch (ClassNotFoundException expected) {
            // The optional entry has no wire.
        }
    }

    @Test(timeout = 60000)
    public void requiredBundleWithoutProvidePermissionIsNotWired() throws Exception {
        Bundle required =
                installRequired("(org.osgi.framework.PackagePermission \"*\" \"exportonly\")");
        required.start();
        Bundle requirer = installRequirer("r", null);

        assertStartFails(requirer);
    }

    @Test(timeout = 60000)
    public void requiredBundleWithProvidePermissionForOtherNameIsNotWired() throws Exception {
        Bundle required =
                installRequired("(org.osgi.framework.BundlePermission \"r\" \"provide\")");
        required.start();
        Bundle requirer = installRequirer("r", null);

        assertStartFails(requirer);
    }

    @Test(timeout = 60000)
    public void requiredBundleWithProvidePermissionForRequirerIsWired() throws Exception {
        Bundle required =
                installRequired("(org.osgi.framework.BundlePermission \"requirer\" \"provide\")");
        required.start();
        Bundle requirer = installRequirer("r", null);

        requirer.start();

        assertSame(
                required.loadClass(Marker.class.getName()),
                requirer.loadClass(Marker.class.getName()));
    }

    @Test(timeout = 60000)
    public void fragmentWithoutRequirePermissionDoesNotAttach() throws Exception {
        Bundle required = installRequired(null);
        required.start();
        Bundle fragment =
                installFragment("(org.osgi.framework.BundlePermission \"h\" \"fragment\")");
        Bundle host = installHost(null);

        host.start();

        assertEquals(Bundle.ACTIVE, host.getState());
        assertEquals(Bundle.INSTALLED, fragment.getState());
        assertNull(packageAdmin.getFragments(host));
    }

    @Test(timeout = 60000)
    public void fragmentRequireUsesPermissionsOfFragment() throws Exception {
        Bundle required = installRequired(null);
        Bundle fragment = installFragment(null);
        Bundle host = installHost("(org.osgi.framework.BundlePermission \"h\" \"host\")");

        host.start();

        assertEquals(Bundle.RESOLVED, fragment.getState());
        assertSame(
                required.loadClass(Marker.class.getName()), host.loadClass(Marker.class.getName()));
    }

    @Test(timeout = 60000)
    public void dynamicImportResolvesAfterRemovalOfRequirePermission() throws Exception {
        Bundle required = installRequired(null);
        required.start();
        Manifest exporterManifest = manifest("exporter");
        String exportedPackage = FragmentMarker.class.getPackage().getName();
        exporterManifest.getMainAttributes().putValue("Export-Package", exportedPackage);
        InputStream exporterJar = jar(exporterManifest, FragmentMarker.class);
        Bundle exporter = context.installBundle("test:exporter", exporterJar);
        Manifest importerManifest = manifest("importer");
        Attributes importerAttributes = importerManifest.getMainAttributes();
        importerAttributes.putValue("Require-Bundle", "r");
        importerAttributes.putValue("DynamicImport-Package", exportedPackage);
        InputStream importerJar = jar(importerManifest);
        Bundle importer = context.installBundle("test:importer", importerJar);
        importer.start();
        ServiceReference reference = context.getServiceReference(PermissionAdmin.class.getName());
        PermissionAdmin permissionAdmin = (PermissionAdmin) context.getService(reference);
        PermissionInfo importOnly =
                new PermissionInfo(
                        PackagePermission.class.getName(), "*", PackagePermission.IMPORT);
        permissionAdmin.setPermissions(importer.getLocation(), new PermissionInfo[] {importOnly});

        Class<?> loaded = importer.loadClass(FragmentMarker.class.getName());

        assertSame(exporter.loadClass(FragmentMarker.class.getName()), loaded);
    }

    private static void assertStartFails(Bundle bundle) {
        try {
            bundle.start();
            fail("Started " + bundle.getSymbolicName());
        } catch (BundleException expected) {
            // The bundle does not resolve.
        }
    }

    private Bundle installRequired(String permissions) throws Exception {
        Manifest manifest = manifest("r");
        manifest.getMainAttributes().putValue("Export-Package", "com.acme.fixture");
        InputStream bundleJar = bundleJar(manifest, permissions, Marker.class);

        return context.installBundle("test:r", bundleJar);
    }

    private Bundle installRequirer(String requires, String permissions) throws Exception {
        Manifest manifest = manifest("requirer");
        manifest.getMainAttributes().putValue("Require-Bundle", requires);
        InputStream bundleJar = bundleJar(manifest, permissions);

        return context.installBundle("test:requirer", bundleJar);
    }

    private Bundle installHost(String permissions) throws Exception {
        Manifest manifest = manifest("h");
        InputStream hostJar = bundleJar(manifest, permissions);

        return context.installBundle("test:h", hostJar);
    }

    private Bundle installFragment(String permissions) throws Exception {
        Manifest manifest = manifest("f");
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Fragment-Host", "h");
        attributes.putValue("Require-Bundle", "r");
        InputStream fragmentJar = bundleJar(manifest, permissions);

        return context.installBundle("test:f", fragmentJar);
    }

    private static InputStream bundleJar(Manifest manifest, String permissions, Class<?>... classes)
            throws Exception {
        if (permissions == null) {
            return jar(manifest, classes);
        }

        Map<String, String> entries = Collections.singletonMap(PERMISSIONS, permissions + "\n");

        return jarWithEntries(manifest, entries, classes);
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
