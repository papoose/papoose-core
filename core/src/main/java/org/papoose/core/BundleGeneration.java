// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.util.Util;

import java.net.URL;
import java.util.Enumeration;
import java.util.List;
import java.util.SortedSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * A generation of a bundle that is not a fragment or an extension. It holds the class loader, the
 * attached fragments and the required bundles of the generation.
 */
public class BundleGeneration extends Generation {
    private BundleClassLoader classLoader;
    private final List<FragmentGeneration> fragments = new CopyOnWriteArrayList<>();
    private final List<BundleGeneration> requiredBundles = new CopyOnWriteArrayList<>();
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock(true);

    /** The write lock of this generation guards this field. */
    private boolean activating;

    /** The write lock of this generation guards this field. */
    private boolean resolvingForStart;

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
     * Returns the fragments of this generation. The caller can change the returned list. A thread
     * can read the list while a different thread changes it. An iterator of the list shows the
     * fragments at the time of its creation.
     *
     * @return the fragment generations
     */
    public List<FragmentGeneration> getFragments() {
        return fragments;
    }

    /**
     * Returns the required bundles of this generation. The caller can change the returned list. A
     * thread can read the list while a different thread changes it. An iterator of the list shows
     * the required bundles at the time of its creation.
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

    /**
     * Tells if the calling thread holds the write lock of this generation.
     *
     * @return {@code true} if the calling thread holds the write lock
     */
    boolean isWriteLockedByCurrentThread() {
        return lock.isWriteLockedByCurrentThread();
    }

    /**
     * Tells if the activation of this generation is in progress. The activation starts before the
     * {@code STARTING} bundle event. It ends after the {@code start} method of the bundle
     * activator. A generation that waits for lazy activation is not in an activation. The caller
     * holds the write lock of this generation.
     *
     * @return {@code true} if the activation is in progress
     */
    boolean isActivating() {
        return activating;
    }

    /**
     * Records if the activation of this generation is in progress. The caller holds the write lock
     * of this generation.
     *
     * @param activating {@code true} if the activation is in progress
     */
    void setActivating(boolean activating) {
        this.activating = activating;
    }

    /**
     * Tells if a start of this generation resolves the bundle at this time. The caller holds the
     * write lock of this generation.
     *
     * @return {@code true} if the resolution is in progress
     */
    boolean isResolvingForStart() {
        return resolvingForStart;
    }

    /**
     * Records if a start of this generation resolves the bundle at this time. The caller holds the
     * write lock of this generation.
     *
     * @param resolvingForStart {@code true} if the resolution is in progress
     */
    void setResolvingForStart(boolean resolvingForStart) {
        this.resolvingForStart = resolvingForStart;
    }

    @Override
    public Enumeration<URL> getResources(String name) {
        return null; // TODO: Implement this method.
    }

    @Override
    public Class<?> loadClass(String name) {
        return null; // TODO: Implement this method.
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
