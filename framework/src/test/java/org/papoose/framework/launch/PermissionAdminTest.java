// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.AdminPermission;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.SynchronousBundleListener;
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

/** Tests the permissions that the permission admin service gives to the code of a bundle. */
public class PermissionAdminTest {
    private static final PermissionInfo[] READ_A = {
        new PermissionInfo(PropertyPermission.class.getName(), "a", "read")
    };
    private static final PermissionInfo[] READ_B = {
        new PermissionInfo(PropertyPermission.class.getName(), "b", "read")
    };
    private static final String IMPLICIT_ACTIONS = "resource,metadata,class,context";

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
    public void codeOfBundleHasPermissionsSetBeforeInstall() throws Exception {
        permissionAdmin.setPermissions("test:code", READ_A);
        Bundle bundle = installBundle("code");

        ProtectionDomain domain = domainOf(bundle);

        assertTrue(domain.implies(new PropertyPermission("a", "read")));
        assertFalse(domain.implies(new PropertyPermission("b", "read")));
        assertFalse(domain.implies(new RuntimePermission("x")));
    }

    @Test(timeout = 60000)
    public void codeOfBundleHasPermissionsSetDuringInstall() throws Exception {
        SynchronousBundleListener listener =
                (BundleEvent event) -> {
                    if (event.getType() == BundleEvent.INSTALLED) {
                        Bundle installed = event.getBundle();
                        permissionAdmin.setPermissions(installed.getLocation(), READ_A);
                    }
                };
        context.addBundleListener(listener);
        Bundle bundle = installBundle("code");

        ProtectionDomain domain = domainOf(bundle);

        assertTrue(domain.implies(new PropertyPermission("a", "read")));
        assertFalse(domain.implies(new PropertyPermission("b", "read")));
    }

    @Test(timeout = 60000)
    public void codeOfBundleHasPermissionsSetAfterInstall() throws Exception {
        Bundle bundle = installBundle("code");
        ProtectionDomain domain = domainOf(bundle);

        permissionAdmin.setPermissions("test:code", READ_A);

        assertTrue(domain.implies(new PropertyPermission("a", "read")));
        assertFalse(domain.implies(new PropertyPermission("b", "read")));
    }

    @Test(timeout = 60000)
    public void codeLoadedBeforeUpdateUsesPermissionsSetAfterUpdate() throws Exception {
        Bundle bundle = installBundle("code");
        ProtectionDomain domain = domainOf(bundle);
        InputStream update = jar(manifest("code"), Marker.class);
        bundle.update(update);

        permissionAdmin.setPermissions("test:code", READ_A);

        assertTrue(domain.implies(new PropertyPermission("a", "read")));
        assertFalse(domain.implies(new PropertyPermission("b", "read")));
    }

    @Test(timeout = 60000)
    public void codeOfBundleUsesPermissionsOfItsLocation() throws Exception {
        Bundle one = installBundle("one");
        Bundle two = installBundle("two");
        ProtectionDomain domainOne = domainOf(one);
        ProtectionDomain domainTwo = domainOf(two);

        permissionAdmin.setPermissions("test:one", READ_A);

        assertTrue(domainOne.implies(new PropertyPermission("a", "read")));
        assertFalse(domainOne.implies(new RuntimePermission("x")));
        assertTrue(domainTwo.implies(new RuntimePermission("x")));

        permissionAdmin.setPermissions("test:one", null);

        assertTrue(domainOne.implies(new RuntimePermission("x")));
    }

    @Test(timeout = 60000)
    public void codeOfBundleWithoutPermissionsUsesDefaultPermissions() throws Exception {
        permissionAdmin.setDefaultPermissions(READ_A);
        Bundle bundle = installBundle("code");

        ProtectionDomain domain = domainOf(bundle);

        assertTrue(domain.implies(new PropertyPermission("a", "read")));
        assertFalse(domain.implies(new PropertyPermission("b", "read")));
    }

    @Test(timeout = 60000)
    public void codeOfBundleWithPermissionsDoesNotUseDefaultPermissions() throws Exception {
        permissionAdmin.setDefaultPermissions(READ_B);
        permissionAdmin.setPermissions("test:code", READ_A);
        Bundle bundle = installBundle("code");

        ProtectionDomain domain = domainOf(bundle);

        assertTrue(domain.implies(new PropertyPermission("a", "read")));
        assertFalse(domain.implies(new PropertyPermission("b", "read")));
    }

    @Test(timeout = 60000)
    public void loadedCodeUsesChangedDefaultPermissionsImmediately() throws Exception {
        Bundle bundle = installBundle("code");
        ProtectionDomain domain = domainOf(bundle);

        permissionAdmin.setDefaultPermissions(READ_A);

        assertTrue(domain.implies(new PropertyPermission("a", "read")));
        assertFalse(domain.implies(new PropertyPermission("b", "read")));

        permissionAdmin.setDefaultPermissions(READ_B);

        assertTrue(domain.implies(new PropertyPermission("b", "read")));
        assertFalse(domain.implies(new PropertyPermission("a", "read")));

        permissionAdmin.setDefaultPermissions(null);

        assertTrue(domain.implies(new RuntimePermission("x")));
    }

    @Test(timeout = 60000)
    public void codeOfBundleWithoutPermissionsHasAdminPermissionForItself() throws Exception {
        permissionAdmin.setPermissions("test:code", new PermissionInfo[0]);
        Bundle code = installBundle("code");
        Bundle other = installBundle("other");

        ProtectionDomain domain = domainOf(code);

        assertTrue(domain.implies(new AdminPermission(code, AdminPermission.RESOURCE)));
        assertTrue(domain.implies(new AdminPermission(code, AdminPermission.METADATA)));
        assertTrue(domain.implies(new AdminPermission(code, AdminPermission.CLASS)));
        assertTrue(domain.implies(new AdminPermission(code, AdminPermission.CONTEXT)));
        assertFalse(domain.implies(new AdminPermission(code, AdminPermission.EXECUTE)));
        assertFalse(domain.implies(new AdminPermission(code, AdminPermission.LIFECYCLE)));
        assertFalse(domain.implies(new AdminPermission(other, AdminPermission.RESOURCE)));
    }

    @Test(timeout = 60000)
    public void hasPermissionReportsImplicitAdminPermission() throws Exception {
        permissionAdmin.setPermissions("test:code", READ_A);
        Bundle code = installBundle("code");
        Bundle other = installBundle("other");

        assertTrue(code.hasPermission(new AdminPermission(code, IMPLICIT_ACTIONS)));
        assertFalse(code.hasPermission(new AdminPermission(code, AdminPermission.EXECUTE)));
        assertFalse(code.hasPermission(new AdminPermission(other, AdminPermission.RESOURCE)));
    }

    private Bundle installBundle(String name) throws Exception {
        InputStream bundleJar = jar(manifest(name), Marker.class);

        return context.installBundle("test:" + name, bundleJar);
    }

    private static ProtectionDomain domainOf(Bundle bundle) throws Exception {
        Class<?> marker = bundle.loadClass(Marker.class.getName());

        return marker.getProtectionDomain();
    }
}
