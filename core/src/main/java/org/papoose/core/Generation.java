// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.AdminPermission;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.osgi.framework.Version;
import org.osgi.service.permissionadmin.PermissionInfo;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.spi.ArchiveStore;

import java.net.URL;
import java.security.AccessController;
import java.security.Permission;
import java.security.Permissions;
import java.security.PrivilegedAction;
import java.security.ProtectionDomain;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.SortedSet;

/**
 * One generation of a bundle. A generation holds the bundle controller, the archive store, the
 * state, and the protection domain of that generation.
 */
public abstract class Generation {
    // Marks an archive without a permission resource. Compare by identity.
    private static final List<PermissionInfo> NO_LOCAL_PERMISSIONS = Collections.emptyList();
    private static final String IMPLICIT_ACTIONS =
            AdminPermission.RESOURCE
                    + ","
                    + AdminPermission.METADATA
                    + ","
                    + AdminPermission.CLASS
                    + ","
                    + AdminPermission.CONTEXT;
    private final BundleController bundleController;
    private final ArchiveStore archiveStore;
    private volatile int state = Bundle.INSTALLED;
    private volatile ProtectionDomain protectionDomain;
    private volatile AdminPermission implicitPermission;
    private volatile List<PermissionInfo> localPermissions;

    /**
     * Creates a generation with the state {@code Bundle.INSTALLED}.
     *
     * @param bundleController the bundle controller of the bundle
     * @param archiveStore the archive store of this generation
     */
    protected Generation(BundleController bundleController, ArchiveStore archiveStore) {
        this.bundleController = bundleController;
        this.archiveStore = archiveStore;
    }

    /**
     * Returns the bundle controller of the bundle.
     *
     * @return the bundle controller
     */
    public BundleController getBundleController() {
        return bundleController;
    }

    /**
     * Returns whether this generation is the current generation of its bundle.
     *
     * @return {@code true} if the bundle controller has this generation as its current generation
     */
    public boolean isCurrent() {
        return bundleController.getCurrentGeneration() == this;
    }

    /**
     * Returns the bundle id from the bundle controller.
     *
     * @return the bundle id
     */
    public long getBundleId() {
        return bundleController.getBundleId();
    }

    /**
     * Returns the generation number from the archive store.
     *
     * @return the generation number
     */
    public int getGeneration() {
        return archiveStore.getGeneration();
    }

    /**
     * Returns the archive store of this generation.
     *
     * @return the archive store
     */
    public ArchiveStore getArchiveStore() {
        return archiveStore;
    }

    /**
     * Returns the state of this generation.
     *
     * @return the state, as a {@link Bundle} state constant
     */
    public int getState() {
        return state;
    }

    /**
     * Sets the state of this generation.
     *
     * @param state the new state, as a {@link Bundle} state constant
     */
    public void setState(int state) {
        this.state = state;
    }

    /**
     * Returns the protection domain of this generation.
     *
     * @return the protection domain, or {@code null} if no protection domain is set
     */
    public ProtectionDomain getProtectionDomain() {
        return protectionDomain;
    }

    /**
     * Sets the protection domain of this generation.
     *
     * @param protectionDomain the protection domain
     */
    public void setProtectionDomain(ProtectionDomain protectionDomain) {
        this.protectionDomain = protectionDomain;
    }

    /**
     * Returns the bundle symbolic name from the archive store.
     *
     * @return the bundle symbolic name
     */
    public String getSymbolicName() {
        return getArchiveStore().getBundleSymbolicName();
    }

    /**
     * Returns the bundle version from the archive store.
     *
     * @return the bundle version
     */
    public final Version getVersion() {
        return getArchiveStore().getBundleVersion();
    }

    /**
     * Set the native code descriptions that the bundle store is to use when loading native code
     * libraries.
     *
     * @param nativeCodeDescriptions the sorted set of native code descriptions
     * @throws BundleException if the set of native code descriptions is empty
     */
    public abstract void setNativeCodeDescriptions(
            SortedSet<NativeCodeDescription> nativeCodeDescriptions) throws BundleException;

    /**
     * Returns the resource with the given name.
     *
     * @param name the name of the resource
     * @return the URL of the resource
     */
    public abstract URL getResource(String name);

    /**
     * Returns the resources with the given name.
     *
     * @param name the name of the resources
     * @return the URLs of the resources
     */
    public abstract Enumeration<URL> getResources(String name);

    /**
     * Loads the class with the given name.
     *
     * @param name the name of the class
     * @return the class
     */
    public abstract Class<?> loadClass(String name);

    /**
     * Returns whether this generation has a permission. A generation without a protection domain
     * has all permissions. Each generation also has the implicit admin permission of its bundle,
     * see {@link #hasImplicitPermission(Permission)}.
     *
     * @param object the permission to check
     * @return {@code false} if {@code object} is not a {@link Permission}. Otherwise {@code true}
     *     if this generation has no protection domain, if its protection domain implies the
     *     permission, or if the implicit admin permission implies it.
     */
    public boolean hasPermission(Object object) {
        if (!(object instanceof Permission)) {
            return false;
        }

        Permission permission = (Permission) object;
        ProtectionDomain domain = getProtectionDomain();

        return domain == null || domain.implies(permission) || hasImplicitPermission(permission);
    }

    /**
     * Returns whether this generation has a permission, with the local permissions of its archive
     * as a limit. Without a security manager, each generation has all permissions. A generation
     * without a protection domain has all permissions. An archive without the permission resource
     * {@code OSGI-INF/permissions.perm} sets no limit. The implicit admin permission of the bundle
     * is not limited, see {@link #hasImplicitPermission(Permission)}. The method reads the
     * permission resource only at the first call.
     *
     * @param permission the permission to check
     * @return {@code true} if no security manager is installed, if the protection domain and the
     *     local permissions both imply the permission, or if the implicit admin permission implies
     *     it
     */
    public boolean isPermitted(Permission permission) {
        if (System.getSecurityManager() == null) {
            return true;
        }

        List<PermissionInfo> local = getLocalPermissions();
        ClassLoader classSpace = Generation.class.getClassLoader();
        BundlePermissionCollection collection =
                new BundlePermissionCollection(this, new Permissions(), local, classSpace);

        return collection.implies(permission);
    }

    private List<PermissionInfo> getLocalPermissions() {
        List<PermissionInfo> result = localPermissions;
        if (result == null) {
            ArchiveStore store = getArchiveStore();
            List<PermissionInfo> read =
                    AccessController.doPrivileged(
                            (PrivilegedAction<List<PermissionInfo>>)
                                    () -> LocalPermissions.read(store));
            result = read == null ? NO_LOCAL_PERMISSIONS : Collections.unmodifiableList(read);
            localPermissions = result;
        }

        return result == NO_LOCAL_PERMISSIONS ? null : result;
    }

    /**
     * Returns whether the implicit admin permission of the bundle implies a permission. The
     * implicit permission is {@code AdminPermission("(id=<bundle id>)",
     * "resource,metadata,class,context")}. The framework gives it to each bundle, and neither the
     * Permission Admin service nor local permissions can remove it.
     *
     * @param permission the permission to check
     * @return {@code true} if the permission is an {@link AdminPermission} that the implicit
     *     permission implies
     */
    boolean hasImplicitPermission(Permission permission) {
        if (!(permission instanceof AdminPermission)) {
            return false;
        }

        AdminPermission implicit = implicitPermission;
        if (implicit == null) {
            String filter = "(id=" + getBundleId() + ")";
            implicit = new AdminPermission(filter, IMPLICIT_ACTIONS);
            implicitPermission = implicit;
        }

        return implicit.implies(permission);
    }
}
