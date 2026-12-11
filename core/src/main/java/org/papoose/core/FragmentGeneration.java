// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.BundleException;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.spi.ArchiveStore;

import java.net.URL;
import java.util.Enumeration;
import java.util.SortedSet;

/**
 * A generation of a fragment bundle. A fragment generation holds a reference to its host bundle
 * generation.
 */
public class FragmentGeneration extends Generation {
    private BundleGeneration host;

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
     * Returns the host bundle generation of this fragment.
     *
     * @return the host bundle generation, or {@code null} if no host is set
     */
    public BundleGeneration getHost() {
        return host;
    }

    /**
     * Sets the host bundle generation of this fragment.
     *
     * @param host the host bundle generation
     */
    public void setHost(BundleGeneration host) {
        this.host = host;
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

    @Override
    public boolean hasPermission(Object object) {
        return false; // TODO: Implement this method.
    }
}
