// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.security.Permission;
import java.security.PermissionCollection;
import java.security.Permissions;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import org.osgi.service.permissionadmin.PermissionInfo;


/**
 *
 */
class BundlePermissionCollection extends PermissionCollection
{
    private final static String CLASS_NAME = BundlePermissionCollection.class.getName();
    private final static Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final static Map<String, PermissionInfo> PERMISSION_INFO = new HashMap<String, PermissionInfo>();
    private final static Set<PermissionInfo> DEFAULT_PERMISSION_INFO = new HashSet<PermissionInfo>();
    private final static Map<String, Permissions> PERMISSIONS = new HashMap<String, Permissions>();
    private final static Permissions DEFAULT_PERMISSIONS = new Permissions();
    private final Permissions permissions = new Permissions();
    private final String location;

    BundlePermissionCollection(String location, PermissionCollection permissionCollection)
    {
        assert location != null;

        this.location = location;

        Enumeration<Permission> enumeration = permissionCollection.elements();
        while (enumeration.hasMoreElements())
        {
            permissions.add(enumeration.nextElement());
        }
    }

    public void add(Permission permission)
    {
        if (isReadOnly()) throw new SecurityException("Collection is read only");

        permissions.add(permission);
    }

    public boolean implies(Permission permission)
    {
        Permissions p = PERMISSIONS.get(location);
        if (p == null) p = DEFAULT_PERMISSIONS;

        return p.implies(permission) || permissions.implies(permission);
    }

    public Enumeration<Permission> elements()
    {
        Permissions p = PERMISSIONS.get(location);
        if (p == null) p = DEFAULT_PERMISSIONS;

        return p.elements();
    }

    static Map<String, PermissionInfo> getPermissionInfo()
    {
        return PERMISSION_INFO;
    }

    static Set<PermissionInfo> getDefaultPermissionInfo()
    {
        return DEFAULT_PERMISSION_INFO;
    }

}
