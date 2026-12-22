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
}
