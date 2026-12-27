// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.fragment.FragmentMarker;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundlePermission;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.permissionadmin.PermissionAdmin;
import org.osgi.service.permissionadmin.PermissionInfo;
import org.papoose.core.PapooseConstants;
import org.papoose.core.PapooseFrameworkFactory;

import java.io.InputStream;
import java.security.ProtectionDomain;
import java.util.HashMap;
import java.util.Map;
import java.util.PropertyPermission;
import java.util.jar.Manifest;

/** Tests the protection domain of the classes that a host loads from a fragment. */
public class FragmentProtectionDomainTest {
    private Framework framework;
    private BundleContext context;
    private PermissionAdmin permissionAdmin;

    @Before
    public void setUp() throws Exception {
        Map<String, String> configuration = new HashMap<>();
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_STORE_TYPE, "MEMORY");
        configuration.put(PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES, "permission-admin");
        configuration.put("permission-admin", "org.papoose.core.PermissionAdminImpl");

        framework = new PapooseFrameworkFactory().newFramework(configuration);
        framework.init();
        framework.start();

        context = framework.getBundleContext();
        ServiceReference reference = context.getServiceReference(PermissionAdmin.class.getName());
        permissionAdmin = (PermissionAdmin) context.getService(reference);
    }

    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 60000)
    public void classOfFragmentHasPermissionsOfFragment() throws Exception {
        permissionAdmin.setPermissions("test:h", permissions("host.key", BundlePermission.HOST));
        permissionAdmin.setPermissions(
                "test:f", permissions("fragment.key", BundlePermission.FRAGMENT));
        Manifest fragmentManifest = manifest("f");
        fragmentManifest.getMainAttributes().putValue("Fragment-Host", "h");
        InputStream fragmentJar = jar(fragmentManifest, FragmentMarker.class);
        context.installBundle("test:f", fragmentJar);
        InputStream hostJar = jar(manifest("h"));
        Bundle host = context.installBundle("test:h", hostJar);
        host.start();

        Class<?> marker = host.loadClass(FragmentMarker.class.getName());

        ProtectionDomain domain = marker.getProtectionDomain();
        assertTrue(domain.implies(new PropertyPermission("fragment.key", "read")));
        assertFalse(domain.implies(new PropertyPermission("host.key", "read")));
    }

    private static PermissionInfo[] permissions(String key, String bundleAction) {
        return new PermissionInfo[] {
            new PermissionInfo(PropertyPermission.class.getName(), key, "read"),
            new PermissionInfo(BundlePermission.class.getName(), "h", bundleAction)
        };
    }
}
