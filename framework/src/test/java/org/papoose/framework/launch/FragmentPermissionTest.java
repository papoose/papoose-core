// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.jarWithEntries;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.newFramework;
import static org.papoose.framework.launch.TestBundles.packageAdmin;
import static org.papoose.framework.launch.TestBundles.servicesConfiguration;
import static org.papoose.framework.launch.TestBundles.stopAndWait;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;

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
import java.util.jar.Manifest;

/**
 * Tests the {@code HOST} and {@code FRAGMENT} bundle permissions that the attachment of a fragment
 * needs. The bundles set their permissions in {@code OSGI-INF/permissions.perm}. Without a security
 * manager, each bundle has all permissions.
 */
public class FragmentPermissionTest {
    private static final String PERMISSIONS = "OSGI-INF/permissions.perm";

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Policy savedPolicy;
    private Framework framework;
    private BundleContext context;
    private PackageAdmin packageAdmin;

    @Before
    public void setUp() {
        savedPolicy = Policy.getPolicy();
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
    public void hostWithoutHostPermissionGetsFragmentWithoutSecurity() throws Exception {
        startFramework(false);
        Bundle fragment = installFragment(null);
        Bundle host = installHost("(org.osgi.framework.PackagePermission \"*\" \"import\")");

        host.start();

        assertEquals(Bundle.RESOLVED, fragment.getState());
        assertArrayEquals(new Bundle[] {fragment}, packageAdmin.getFragments(host));
    }

    @Test(timeout = 60000)
    public void fragmentWithoutFragmentPermissionAttachesWithoutSecurity() throws Exception {
        startFramework(false);
        Bundle fragment = installFragment("(org.osgi.framework.BundlePermission \"h\" \"host\")");
        Bundle host = installHost(null);

        host.start();

        assertEquals(Bundle.RESOLVED, fragment.getState());
        assertArrayEquals(new Bundle[] {host}, packageAdmin.getHosts(fragment));
    }

    @Test(timeout = 60000)
    public void hostWithoutHostPermissionGetsNoFragment() throws Exception {
        startFramework(true);
        Bundle fragment = installFragment(null);
        Bundle host = installHost("(org.osgi.framework.PackagePermission \"*\" \"import\")");

        host.start();

        assertEquals(Bundle.INSTALLED, fragment.getState());
        assertNull(packageAdmin.getFragments(host));
    }

    @Test(timeout = 60000)
    public void hostWithHostPermissionGetsFragment() throws Exception {
        startFramework(true);
        Bundle fragment = installFragment(null);
        Bundle host = installHost("(org.osgi.framework.BundlePermission \"h\" \"host\")");

        host.start();

        assertEquals(Bundle.RESOLVED, fragment.getState());
        assertArrayEquals(new Bundle[] {fragment}, packageAdmin.getFragments(host));
    }

    @Test(timeout = 60000)
    public void fragmentWithoutFragmentPermissionDoesNotAttach() throws Exception {
        startFramework(true);
        Bundle fragment = installFragment("(org.osgi.framework.BundlePermission \"h\" \"host\")");
        Bundle host = installHost(null);

        host.start();

        assertEquals(Bundle.INSTALLED, fragment.getState());
        assertNull(packageAdmin.getFragments(host));
        assertNull(packageAdmin.getHosts(fragment));
    }

    @Test(timeout = 60000)
    public void fragmentWithFragmentPermissionAttaches() throws Exception {
        startFramework(true);
        Bundle fragment =
                installFragment("(org.osgi.framework.BundlePermission \"h\" \"fragment\")");
        Bundle host = installHost(null);

        host.start();

        assertEquals(Bundle.RESOLVED, fragment.getState());
    }

    private void startFramework(boolean security) throws Exception {
        Map<String, String> properties = servicesConfiguration();
        if (security) {
            Policy.setPolicy(new AllPermissionPolicy());
            properties.put(Constants.FRAMEWORK_SECURITY, Constants.FRAMEWORK_SECURITY_OSGI);
        }

        framework = newFramework(storage.getRoot(), properties);
        framework.start();
        context = framework.getBundleContext();
        packageAdmin = packageAdmin(context);
    }

    private Bundle installHost(String permissions) throws Exception {
        Manifest manifest = manifest("h");
        InputStream hostJar = bundleJar(manifest, permissions);

        return context.installBundle("test:h", hostJar);
    }

    private Bundle installFragment(String permissions) throws Exception {
        Manifest manifest = manifest("f");
        manifest.getMainAttributes().putValue("Fragment-Host", "h");
        InputStream fragmentJar = bundleJar(manifest, permissions);

        return context.installBundle("test:f", fragmentJar);
    }

    private static InputStream bundleJar(Manifest manifest, String permissions) throws Exception {
        if (permissions == null) {
            return jar(manifest);
        }

        return jarWithEntries(manifest, Collections.singletonMap(PERMISSIONS, permissions + "\n"));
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
