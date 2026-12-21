// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.service.permissionadmin.PermissionInfo;

import java.io.NotSerializableException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.security.AccessController;
import java.security.AllPermission;
import java.security.Permission;
import java.security.PermissionCollection;
import java.security.Permissions;
import java.security.PrivilegedAction;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/** */
class BundlePermissionCollection extends PermissionCollection {
    private static final long serialVersionUID = 1L;
    private static final String CLASS_NAME = BundlePermissionCollection.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private static final Map<String, PermissionInfo> PERMISSION_INFO = new HashMap<>();
    private static final Set<PermissionInfo> DEFAULT_PERMISSION_INFO = new HashSet<>();
    private static final Map<String, Permissions> PERMISSIONS = new HashMap<>();
    private static final Permissions DEFAULT_PERMISSIONS = new Permissions();
    private static final Permissions ALL_PERMISSIONS = new Permissions();
    private final Permissions permissions = new Permissions();
    private final String location;
    private final transient List<PermissionInfo> localPermissions;
    private final transient ClassLoader classSpace;

    static {
        ALL_PERMISSIONS.add(new AllPermission());
        ALL_PERMISSIONS.setReadOnly();
    }

    BundlePermissionCollection(String location, PermissionCollection permissionCollection) {
        this(location, permissionCollection, null, null);
    }

    /**
     * Creates the permissions of a bundle that can have local permissions. A permission that is not
     * in {@code permissionCollection} must also be implied by the local permissions. A local
     * permission counts only if the class of the checked permission is on the class path of the
     * framework, or if {@code classSpace} loads the same class for its name.
     *
     * @param location the location of the bundle
     * @param permissionCollection the permissions that the bundle always has
     * @param localPermissions the local permissions of the bundle, or {@code null} if the bundle
     *     has no permission resource
     * @param classSpace the class loader of the bundle, not {@code null} if {@code
     *     localPermissions} is not {@code null}
     */
    BundlePermissionCollection(
            String location,
            PermissionCollection permissionCollection,
            List<PermissionInfo> localPermissions,
            ClassLoader classSpace) {
        assert location != null;
        assert localPermissions == null || classSpace != null;

        this.location = location;
        this.localPermissions =
                localPermissions == null ? null : Collections.unmodifiableList(localPermissions);
        this.classSpace = classSpace;

        Enumeration<Permission> enumeration = permissionCollection.elements();
        while (enumeration.hasMoreElements()) {
            permissions.add(enumeration.nextElement());
        }
    }

    public void add(Permission permission) {
        if (isReadOnly()) {
            throw new SecurityException("Collection is read only");
        }

        permissions.add(permission);
    }

    public boolean implies(Permission permission) {
        Permissions p = locationPermissions();

        return (p.implies(permission) && isLocallyPermitted(permission))
                || permissions.implies(permission);
    }

    public Enumeration<Permission> elements() {
        Permissions p = locationPermissions();

        return p.elements();
    }

    /**
     * Returns the permissions of the location of this collection. A location without permissions
     * uses the default permissions. If no default permissions are set, the location has {@link
     * AllPermission}.
     */
    private Permissions locationPermissions() {
        Permissions p = PERMISSIONS.get(location);
        if (p != null) {
            return p;
        }

        return DEFAULT_PERMISSION_INFO.isEmpty() ? ALL_PERMISSIONS : DEFAULT_PERMISSIONS;
    }

    private boolean isLocallyPermitted(Permission permission) {
        if (localPermissions == null) {
            return true;
        }

        return AccessController.doPrivileged(
                (PrivilegedAction<Boolean>) () -> impliedByLocalPermissions(permission));
    }

    private boolean impliedByLocalPermissions(Permission permission) {
        Class<?> type = permission.getClass();
        boolean visible = isVisible(type);

        for (PermissionInfo info : localPermissions) {
            if (AllPermission.class.getName().equals(info.getType())) {
                return true;
            }
            if (visible && type.getName().equals(info.getType())) {
                Permission local = createPermission(type, info);
                if (local != null && local.implies(permission)) {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * Returns whether a permission class is on the class path of the framework, or is the class
     * that the class space of the bundle loads for its name.
     */
    private boolean isVisible(Class<?> type) {
        if (!(type.getClassLoader() instanceof BundleClassLoader)) {
            return true;
        }

        try {
            return classSpace.loadClass(type.getName()) == type;
        } catch (ClassNotFoundException notInClassSpace) {
            return false;
        }
    }

    /**
     * Creates a permission of a class from a permission info. The class must have a public
     * constructor that takes the name and the actions, the name only, or no argument.
     *
     * @return the permission, or {@code null} if the class has no such constructor or the
     *     constructor fails
     */
    private static Permission createPermission(Class<?> type, PermissionInfo info) {
        String name = info.getName();
        String actions = info.getActions();

        try {
            if (actions != null) {
                Constructor<?> constructor = type.getConstructor(String.class, String.class);
                return (Permission) constructor.newInstance(name, actions);
            }
            if (name != null) {
                Constructor<?> constructor = type.getConstructor(String.class);
                return (Permission) constructor.newInstance(name);
            }
            Constructor<?> constructor = type.getConstructor();
            return (Permission) constructor.newInstance();
        } catch (NoSuchMethodException
                | InstantiationException
                | IllegalAccessException
                | InvocationTargetException e) {
            LOGGER.log(Level.FINE, "Unable to create local permission " + info, e);
            return null;
        }
    }

    /**
     * Refuses to serialize this collection. The local permissions and the class space of a bundle
     * are not serializable.
     *
     * @param out the stream
     * @throws NotSerializableException always
     */
    private void writeObject(ObjectOutputStream out) throws NotSerializableException {
        throw new NotSerializableException(CLASS_NAME);
    }

    /**
     * Refuses to deserialize this collection. The local permissions and the class space of a bundle
     * are not serializable.
     *
     * @param in the stream
     * @throws NotSerializableException always
     */
    private void readObject(ObjectInputStream in) throws NotSerializableException {
        throw new NotSerializableException(CLASS_NAME);
    }

    static Map<String, PermissionInfo> getPermissionInfo() {
        return PERMISSION_INFO;
    }

    static Set<PermissionInfo> getDefaultPermissionInfo() {
        return DEFAULT_PERMISSION_INFO;
    }
}
