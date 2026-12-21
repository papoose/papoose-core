// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.security.AllPermission;
import java.security.Permissions;

/** Tests the permissions of a bundle that has no permissions of its own. */
public class BundlePermissionCollectionTest {
    @Test
    public void bundleWithoutPermissionsAndWithoutDefaultsHasAllPermission() {
        BundlePermissionCollection collection =
                new BundlePermissionCollection("file:/bundle.jar", new Permissions());

        assertTrue(collection.implies(new RuntimePermission("accessDeclaredMembers")));
        assertTrue(collection.implies(new AllPermission()));
    }
}
