// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;
import com.acme.fixture.permission.GrantingPermission;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.AdminPermission;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.launch.Framework;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.security.Permission;
import java.security.ProtectionDomain;
import java.util.PropertyPermission;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/** Tests the local permissions that a bundle sets in {@code OSGI-INF/permissions.perm}. */
public class LocalPermissionsTest {
    private static final String GRANTING_PACKAGE = GrantingPermission.class.getPackage().getName();
    private static final String GRANTING_INFO =
            "(" + GrantingPermission.class.getName() + " \"*\" \"*\")";

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Framework framework;
    private BundleContext context;

    @Before
    public void setUp() throws Exception {
        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();
    }

    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 60000)
    public void bundleWithoutLocalPermissionsHasAllPermission() throws Exception {
        Bundle bundle = installBundle("plain", null, null);

        ProtectionDomain domain = domainOf(bundle);

        assertTrue(domain.implies(new RuntimePermission("anything")));
    }

    @Test(timeout = 60000)
    public void localPermissionsLimitThePermissionsOfTheBundle() throws Exception {
        String permissions =
                "# comment\n  // comment\n\n(java.util.PropertyPermission \"a\" \"read\")\n";
        Bundle bundle = installBundle("limited", null, permissions);

        ProtectionDomain domain = domainOf(bundle);

        assertTrue(domain.implies(new PropertyPermission("a", "read")));
        assertFalse(domain.implies(new PropertyPermission("b", "read")));
        assertFalse(domain.implies(new RuntimePermission("anything")));
    }

    @Test(timeout = 60000)
    public void localPermissionsDoNotRemoveImplicitAdminPermission() throws Exception {
        String permissions = "(java.util.PropertyPermission \"a\" \"read\")\n";
        Bundle bundle = installBundle("limited", null, permissions);

        ProtectionDomain domain = domainOf(bundle);

        assertTrue(domain.implies(new AdminPermission(bundle, "resource,metadata,class,context")));
        assertFalse(domain.implies(new AdminPermission(bundle, AdminPermission.EXECUTE)));
    }

    @Test(timeout = 60000)
    public void localPermissionCountsOnlyForClassInClassSpaceOfBundle() throws Exception {
        Manifest exporterManifest = manifest("exporter");
        exporterManifest.getMainAttributes().putValue("Export-Package", GRANTING_PACKAGE);
        InputStream exporterJar = jar(exporterManifest, null, GrantingPermission.class);
        Bundle exporter = context.installBundle("test:exporter", exporterJar);
        Bundle importer = installBundle("importer", GRANTING_PACKAGE, GRANTING_INFO);
        Bundle isolated = installBundle("isolated", null, GRANTING_INFO);
        Class<?> type = exporter.loadClass(GrantingPermission.class.getName());
        Constructor<?> constructor = type.getConstructor(String.class, String.class);
        Permission permission = (Permission) constructor.newInstance("x", "");

        ProtectionDomain importerDomain = domainOf(importer);
        ProtectionDomain isolatedDomain = domainOf(isolated);

        assertTrue(importerDomain.implies(permission));
        assertFalse(isolatedDomain.implies(permission));
    }

    private Bundle installBundle(String symbolicName, String imports, String permissions)
            throws Exception {
        Manifest manifest = manifest(symbolicName);
        if (imports != null) {
            manifest.getMainAttributes().putValue("Import-Package", imports);
        }
        InputStream bundleJar = jar(manifest, permissions, Marker.class);

        return context.installBundle("test:" + symbolicName, bundleJar);
    }

    private static ProtectionDomain domainOf(Bundle bundle) throws Exception {
        Class<?> marker = bundle.loadClass(Marker.class.getName());

        return marker.getProtectionDomain();
    }

    private static InputStream jar(Manifest manifest, String permissions, Class<?> type)
            throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            if (permissions != null) {
                out.putNextEntry(new JarEntry("OSGI-INF/permissions.perm"));
                byte[] content = permissions.getBytes(StandardCharsets.UTF_8);
                out.write(content);
                out.closeEntry();
            }
            String path = type.getName().replace('.', '/') + ".class";
            out.putNextEntry(new JarEntry(path));
            try (InputStream in =
                    LocalPermissionsTest.class.getClassLoader().getResourceAsStream(path)) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    out.write(buffer, 0, count);
                }
            }
            out.closeEntry();
        }

        return new ByteArrayInputStream(bytes.toByteArray());
    }
}
