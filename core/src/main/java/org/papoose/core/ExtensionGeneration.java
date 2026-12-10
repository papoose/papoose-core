// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.net.URL;
import java.util.Enumeration;
import java.util.SortedSet;

import org.osgi.framework.BundleException;

import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.spi.ArchiveStore;


/**
 * A generation of an extension bundle.
 */
public abstract class ExtensionGeneration extends Generation
{
    /**
     * Creates an extension generation.
     *
     * @param bundleController the bundle controller of the bundle
     * @param archiveStore the archive store of this generation
     */
    protected ExtensionGeneration(BundleController bundleController, ArchiveStore archiveStore)
    {
        super(bundleController, archiveStore);
    }

    public void setNativeCodeDescriptions(SortedSet<NativeCodeDescription> nativeCodeDescriptions) throws BundleException
    {
        // TODO: Implement this method.
    }

    public URL getResource(String name)
    {
        return null;  // TODO: Implement this method.
    }

    public Enumeration<URL> getResources(String name)
    {
        return null;  // TODO: Implement this method.
    }

    public Class<?> loadClass(String name)
    {
        return null;  // TODO: Implement this method.
    }

    public boolean hasPermission(Object object)
    {
        return false;  // TODO: Implement this method.
    }
}
