// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.util.Util;

import java.net.URL;
import java.security.Permission;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.SortedSet;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * A generation of a bundle that is not a fragment or an extension. It holds the class loader, the
 * attached fragments and the required bundles of the generation.
 */
public class BundleGeneration extends Generation {
    private BundleClassLoader classLoader;
    private final List<FragmentGeneration> fragments = new ArrayList<>();
    private final List<BundleGeneration> requiredBundles = new ArrayList<>();
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock(true);

    /**
     * Creates a bundle generation.
     *
     * @param bundleController the bundle controller of the bundle
     * @param archiveStore the archive store of this generation
     */
    public BundleGeneration(BundleController bundleController, ArchiveStore archiveStore) {
        super(bundleController, archiveStore);
    }

    /**
     * Tells if this generation is resolved. A generation is resolved if its state is {@code
     * RESOLVED}, {@code STARTING}, {@code STOPPING} or {@code ACTIVE}.
     *
     * @return {@code true} if the generation is resolved
     */
    public boolean isResolved() {
        return (getState() & (Bundle.RESOLVED | Bundle.STARTING | Bundle.STOPPING | Bundle.ACTIVE))
                != 0;
    }

    /**
     * Returns the class loader of this generation.
     *
     * @return the class loader, or {@code null} before a call to {@link
     *     #setClassLoader(BundleClassLoader)}
     */
    public BundleClassLoader getClassLoader() {
        return classLoader;
    }

    /**
     * Sets the class loader of this generation.
     *
     * @param classLoader the class loader
     */
    public void setClassLoader(BundleClassLoader classLoader) {
        this.classLoader = classLoader;
    }

    /**
     * Returns the fragments of this generation. The caller can change the returned list.
     *
     * @return the fragment generations
     */
    public List<FragmentGeneration> getFragments() {
        return fragments;
    }

    /**
     * Returns the required bundles of this generation. The caller can change the returned list.
     *
     * @return the required bundle generations
     */
    public List<BundleGeneration> getRequiredBundles() {
        return requiredBundles;
    }

    @Override
    public URL getResource(String name) {
        return null; // TODO: Implement this method.
    }

    /**
     * Returns the fair read-write lock of this generation.
     *
     * @return the lock
     */
    public ReadWriteLock getLock() {
        return lock;
    }

    @Override
    public Enumeration<URL> getResources(String name) {
        return null; // TODO: Implement this method.
    }

    @Override
    public Class<?> loadClass(String name) {
        return null; // TODO: Implement this method.
    }

    /**
     * Returns whether this generation has a permission. A generation without a protection domain
     * has all permissions.
     *
     * @param object the permission to check
     * @return {@code false} if {@code object} is not a {@link Permission}. Otherwise {@code true}
     *     if this generation has no protection domain, or if its protection domain implies the
     *     permission.
     */
    @Override
    public boolean hasPermission(Object object) {
        if (!(object instanceof Permission)) {
            return false;
        }

        ProtectionDomain domain = getProtectionDomain();

        return domain == null || domain.implies((Permission) object);
    }

    @Override
    public void setNativeCodeDescriptions(SortedSet<NativeCodeDescription> nativeCodeDescriptions)
            throws BundleException {
        // TODO: Implement this method.
    }

    @Override
    public String toString() {
        return "["
                + getBundleId()
                + "]:"
                + Util.bundleStateToString(getState())
                + " "
                + getSymbolicName()
                + " - "
                + getVersion();
    }
}
