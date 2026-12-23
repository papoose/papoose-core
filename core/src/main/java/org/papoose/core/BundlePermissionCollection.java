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
import java.security.ProtectionDomain;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/** */
class BundlePermissionCollection extends PermissionCollection {
    private static final long serialVersionUID = 1L;
    private static final String CLASS_NAME = BundlePermissionCollection.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private static final Permissions ALL_PERMISSIONS = new Permissions();
    private final Permissions permissions = new Permissions();
    private final transient Generation generation;
    private final transient List<PermissionInfo> localPermissions;
    private final transient ClassLoader classSpace;

    static {
        ALL_PERMISSIONS.add(new AllPermission());
        ALL_PERMISSIONS.setReadOnly();
    }

    BundlePermissionCollection(Generation generation, PermissionCollection permissionCollection) {
        this(generation, permissionCollection, null, null);
    }

    /**
     * Creates the permissions of a bundle that can have local permissions. A permission that is not
     * in {@code permissionCollection} must also be implied by the local permissions. A local
     * permission counts only if the class of the checked permission is on the class path of the
     * framework, or if {@code classSpace} loads the same class for its name.
     *
     * <p>The other permissions of the bundle are those of the protection domain of {@code
     * generation} at the time of each check. If the generation has no protection domain, the bundle
     * has {@link AllPermission}.
     *
     * <p>The collection always implies the implicit admin permission of the bundle, see {@link
     * Generation#hasImplicitPermission(Permission)}. The local permissions do not limit it.
     *
     * @param generation the generation that loads the classes of this collection
     * @param permissionCollection the permissions that the bundle always has
     * @param localPermissions the local permissions of the bundle, or {@code null} if the bundle
     *     has no permission resource
     * @param classSpace the class loader of the bundle, not {@code null} if {@code
     *     localPermissions} is not {@code null}
     */
    BundlePermissionCollection(
            Generation generation,
            PermissionCollection permissionCollection,
            List<PermissionInfo> localPermissions,
            ClassLoader classSpace) {
        assert generation != null;
        assert localPermissions == null || classSpace != null;

        this.generation = generation;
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
        if (generation.hasImplicitPermission(permission)) {
            return true;
        }

        return (isAssigned(permission) && isLocallyPermitted(permission))
                || permissions.implies(permission);
    }

    public Enumeration<Permission> elements() {
        ProtectionDomain domain = generation.getProtectionDomain();
        if (domain == null) {
            return ALL_PERMISSIONS.elements();
        }

        PermissionCollection assigned = domain.getPermissions();

        return assigned.elements();
    }

    /**
     * Returns whether the protection domain that the generation has now implies a permission. A
     * generation without a protection domain has {@link AllPermission}.
     */
    private boolean isAssigned(Permission permission) {
        ProtectionDomain domain = generation.getProtectionDomain();
        if (domain == null) {
            return true;
        }

        return domain.implies(permission);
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
}
