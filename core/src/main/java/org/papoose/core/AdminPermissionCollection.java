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
        //Todo: change body of implemented methods use File | Settings | File Templates.
    }

    public boolean implies(Permission permission)
    {
        return false;  //Todo: change body of implemented methods use File | Settings | File Templates.
    }

    public Enumeration<Permission> elements()
    {
        return null;  //Todo: change body of implemented methods use File | Settings | File Templates.
    }
}
