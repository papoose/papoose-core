// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.BundleException;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.spi.ArchiveStore;

import java.net.URL;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.List;
import java.util.SortedSet;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A generation of a fragment bundle. A fragment generation holds the host bundle generations that
 * it is attached to.
 */
public class FragmentGeneration extends Generation {
    private final CopyOnWriteArrayList<BundleGeneration> hosts = new CopyOnWriteArrayList<>();

    /**
     * Creates a fragment generation with no host.
     *
     * @param bundleController the bundle controller of the bundle
     * @param archiveStore the archive store of this generation
     */
    public FragmentGeneration(BundleController bundleController, ArchiveStore archiveStore) {
        super(bundleController, archiveStore);
    }

    @Override
    public void setNativeCodeDescriptions(SortedSet<NativeCodeDescription> nativeCodeDescriptions)
            throws BundleException {
        // TODO: Implement this method.
    }

    /**
     * Returns the first host bundle generation of this fragment.
     *
     * @return the host bundle generation that this fragment was attached to first, or {@code null}
     *     if this fragment has no host
     */
    public BundleGeneration getHost() {
        Iterator<BundleGeneration> iterator = hosts.iterator();

        return iterator.hasNext() ? iterator.next() : null;
    }

    /**
     * Returns the host bundle generations of this fragment, in the order of attachment. A thread
     * can read the hosts while a different thread adds or removes a host.
     *
     * @return an unmodifiable view of the host bundle generations
     */
    public List<BundleGeneration> getHosts() {
        return Collections.unmodifiableList(hosts);
    }

    /**
     * Sets the host bundle generation of this fragment. After this call, the given host is the only
     * host of this fragment.
     *
     * @param host the host bundle generation, or {@code null} to remove all hosts
     */
    public void setHost(BundleGeneration host) {
        if (host == null) {
            hosts.clear();
        } else {
            hosts.retainAll(Collections.singletonList(host));
            hosts.addIfAbsent(host);
        }
    }

    /**
     * Adds a host bundle generation to this fragment. If this fragment already has the host, the
     * method does nothing.
     *
     * @param host the host bundle generation
     */
    public void addHost(BundleGeneration host) {
        hosts.addIfAbsent(host);
    }

    /**
     * Removes a host bundle generation from this fragment.
     *
     * @param host the host bundle generation
     * @return {@code true} if this fragment had the host
     */
    public boolean removeHost(BundleGeneration host) {
        return hosts.remove(host);
    }

    @Override
    public URL getResource(String name) {
        return null; // TODO: Implement this method.
    }

    @Override
    public Enumeration<URL> getResources(String name) {
        return null; // TODO: Implement this method.
    }

    @Override
    public Class<?> loadClass(String name) {
        return null; // TODO: Implement this method.
    }
}
