// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;
import org.osgi.service.permissionadmin.PermissionInfo;

import java.util.Arrays;

/** Tests the permission table of the permission admin service. */
public class PermissionAdminImplTest {
    private static final PermissionInfo[] ALL_PERMISSION = {
        new PermissionInfo("java.security.AllPermission", null, null)
    };
    private static final PermissionInfo READ_A =
            new PermissionInfo("java.util.PropertyPermission", "a", "read");
    private static final PermissionInfo READ_B =
            new PermissionInfo("java.util.PropertyPermission", "b", "read");

    @Test
    public void getLocationsReturnsNullWhenNoLocationHasPermissions() {
        PermissionAdminImpl permissionAdmin = new PermissionAdminImpl();

        assertNull(permissionAdmin.getLocations());
    }

    @Test
    public void getLocationsReturnsEachLocationThatHasPermissions() {
        PermissionAdminImpl permissionAdmin = new PermissionAdminImpl();
        permissionAdmin.setPermissions("file:/a.jar", ALL_PERMISSION);
        permissionAdmin.setPermissions("file:/b.jar", ALL_PERMISSION);

        String[] locations = permissionAdmin.getLocations();

        Arrays.sort(locations);
        assertArrayEquals(new String[] {"file:/a.jar", "file:/b.jar"}, locations);
    }

    @Test
    public void getLocationsOmitsLocationWhosePermissionsAreRemoved() {
        PermissionAdminImpl permissionAdmin = new PermissionAdminImpl();
        permissionAdmin.setPermissions("file:/a.jar", ALL_PERMISSION);
        permissionAdmin.setPermissions("file:/b.jar", ALL_PERMISSION);
        permissionAdmin.setPermissions("file:/a.jar", null);

        String[] locations = permissionAdmin.getLocations();

        assertArrayEquals(new String[] {"file:/b.jar"}, locations);
    }

    @Test
    public void getPermissionsReturnsPermissionsOfLocation() {
        PermissionAdminImpl permissionAdmin = new PermissionAdminImpl();
        permissionAdmin.setPermissions("file:/a.jar", new PermissionInfo[] {READ_A});

        PermissionInfo[] infos = permissionAdmin.getPermissions("file:/a.jar");

        assertArrayEquals(new PermissionInfo[] {READ_A}, infos);
    }

    @Test
    public void getPermissionsReturnsNullWhenLocationHasNoPermissions() {
        PermissionAdminImpl permissionAdmin = new PermissionAdminImpl();
        permissionAdmin.setPermissions("file:/b.jar", new PermissionInfo[] {READ_A});
        permissionAdmin.setPermissions("file:/b.jar", null);

        assertNull(permissionAdmin.getPermissions("file:/a.jar"));
        assertNull(permissionAdmin.getPermissions("file:/b.jar"));
    }

    @Test
    public void getPermissionsReturnsCopyOfTableEntry() {
        PermissionAdminImpl permissionAdmin = new PermissionAdminImpl();
        permissionAdmin.setPermissions("file:/a.jar", new PermissionInfo[] {READ_A});
        PermissionInfo[] first = permissionAdmin.getPermissions("file:/a.jar");
        first[0] = READ_B;

        PermissionInfo[] second = permissionAdmin.getPermissions("file:/a.jar");

        assertArrayEquals(new PermissionInfo[] {READ_A}, second);
    }

    @Test
    public void getDefaultPermissionsReturnsNullWhenNoDefaultIsSet() {
        PermissionAdminImpl permissionAdmin = new PermissionAdminImpl();

        assertNull(permissionAdmin.getDefaultPermissions());

        permissionAdmin.setDefaultPermissions(new PermissionInfo[] {READ_A});
        permissionAdmin.setDefaultPermissions(null);

        assertNull(permissionAdmin.getDefaultPermissions());
    }

    @Test
    public void getDefaultPermissionsReturnsDefaultPermissions() {
        PermissionAdminImpl permissionAdmin = new PermissionAdminImpl();
        permissionAdmin.setDefaultPermissions(new PermissionInfo[] {READ_A});
        PermissionInfo[] first = permissionAdmin.getDefaultPermissions();
        first[0] = READ_B;

        PermissionInfo[] second = permissionAdmin.getDefaultPermissions();

        assertArrayEquals(new PermissionInfo[] {READ_A}, second);
    }
}
