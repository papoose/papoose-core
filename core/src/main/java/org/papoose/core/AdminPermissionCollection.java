// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.security.Permission;
import java.security.PermissionCollection;
import java.util.Enumeration;

/**
 *
 */
class AdminPermissionCollection extends PermissionCollection
{
    public void add(Permission permission)
    {
        // TODO: Implement this method.
    }

    public boolean implies(Permission permission)
    {
        return false;  // TODO: Implement this method.
    }

    public Enumeration<Permission> elements()
    {
        return null;  // TODO: Implement this method.
    }
}
