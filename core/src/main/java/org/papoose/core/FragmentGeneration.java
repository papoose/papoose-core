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
 *
 */
public class FragmentGeneration extends Generation
{
    private BundleGeneration host;

    public FragmentGeneration(BundleController bundleController, ArchiveStore archiveStore)
    {
        super(bundleController, archiveStore);
    }

    public void setNativeCodeDescriptions(SortedSet<NativeCodeDescription> nativeCodeDescriptions) throws BundleException
    {
        //To change body of implemented methods use File | Settings | File Templates.
    }

    public BundleGeneration getHost()
    {
        return host;
    }

    public void setHost(BundleGeneration host)
    {
        this.host = host;
    }

    public URL getResource(String name)
    {
        return null;  //To change body of implemented methods use File | Settings | File Templates.
    }

    public Enumeration<URL> getResources(String name)
    {
        return null;  //To change body of implemented methods use File | Settings | File Templates.
    }

    public Class<?> loadClass(String name)
    {
        return null;  //To change body of implemented methods use File | Settings | File Templates.
    }

    public boolean hasPermission(Object object)
    {
        return false;  //To change body of implemented methods use File | Settings | File Templates.
    }
}
