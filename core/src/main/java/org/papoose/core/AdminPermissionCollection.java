// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.security.Permission;
import java.security.PermissionCollection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A collection of {@link AdminPermission} objects. The collection implies a permission when one of
 * its members implies that permission. All methods are thread safe.
 */
class AdminPermissionCollection extends PermissionCollection {
    private final List<AdminPermission> permissions = new CopyOnWriteArrayList<>();

    /**
     * Adds a permission to this collection.
     *
     * @param permission the {@code AdminPermission} to add
     * @throws IllegalArgumentException if the permission is not an {@code AdminPermission}
     * @throws SecurityException if this collection is read-only
     */
    @Override
    public void add(Permission permission) {
        if (!(permission instanceof AdminPermission)) {
            throw new IllegalArgumentException("Not an AdminPermission: " + permission);
        }
        if (isReadOnly()) {
            throw new SecurityException("The collection is read-only");
        }

        permissions.add((AdminPermission) permission);
    }

    /**
     * Determines if a member of this collection implies the permission.
     *
     * @param permission the permission to check
     * @return {@code true} if a member implies the permission, {@code false} otherwise
     */
    @Override
    public boolean implies(Permission permission) {
        for (AdminPermission member : permissions) {
            if (member.implies(permission)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the members of this collection.
     *
     * @return an enumeration of the members at the time of the call
     */
    @Override
    public Enumeration<Permission> elements() {
        return Collections.enumeration(Collections.<Permission>unmodifiableList(permissions));
    }
}
