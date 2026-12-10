// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.net.URL;
import java.security.ProtectionDomain;
import java.util.Enumeration;
import java.util.SortedSet;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.osgi.framework.Version;

import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.spi.ArchiveStore;


/**
 *
 */
public abstract class Generation
{
    private final BundleController bundleController;
    private final ArchiveStore archiveStore;
    private volatile int state = Bundle.INSTALLED;
    private volatile ProtectionDomain protectionDomain;

    protected Generation(BundleController bundleController, ArchiveStore archiveStore)
    {
        this.bundleController = bundleController;
        this.archiveStore = archiveStore;
    }

    public BundleController getBundleController()
    {
        return bundleController;
    }

    public long getBundleId()
    {
        return bundleController.getBundleId();
    }

    public int getGeneration()
    {
        return archiveStore.getGeneration();
    }

    public ArchiveStore getArchiveStore()
    {
        return archiveStore;
    }

    public int getState()
    {
        return state;
    }

    public void setState(int state)
    {
        this.state = state;
    }

    public ProtectionDomain getProtectionDomain()
    {
        return protectionDomain;
    }

    public void setProtectionDomain(ProtectionDomain protectionDomain)
    {
        this.protectionDomain = protectionDomain;
    }

    public String getSymbolicName()
    {
        return getArchiveStore().getBundleSymbolicName();
    }

    public final Version getVersion()
    {
        return getArchiveStore().getBundleVersion();
    }

    /**
     * Set the native code descriptions that the bundle store is to use
     * when loading native code libraries.
     *
     * @param nativeCodeDescriptions the sorted set of native code descriptions
     * @throws BundleException if the set of native code descriptions is empty
     */
    public abstract void setNativeCodeDescriptions(SortedSet<NativeCodeDescription> nativeCodeDescriptions) throws BundleException;

    public abstract URL getResource(String name);

    public abstract Enumeration<URL> getResources(String name);

    public abstract Class<?> loadClass(String name);

    public abstract boolean hasPermission(Object object);
}
