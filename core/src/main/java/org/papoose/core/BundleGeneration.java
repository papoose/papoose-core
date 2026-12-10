// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.net.URL;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.SortedSet;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;

import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.util.Util;


/**
 *
 */
public class BundleGeneration extends Generation
{
    private BundleClassLoader classLoader;
    private final List<FragmentGeneration> fragments = new ArrayList<FragmentGeneration>();
    private final List<BundleGeneration> requiredBundles = new ArrayList<BundleGeneration>();
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock(true);

    public BundleGeneration(BundleController bundleController, ArchiveStore archiveStore)
    {
        super(bundleController, archiveStore);
    }

    public boolean isResolved()
    {
        return (getState() & (Bundle.UNINSTALLED | Bundle.INSTALLED)) != 0;
    }

    public BundleClassLoader getClassLoader()
    {
        return classLoader;
    }

    public void setClassLoader(BundleClassLoader classLoader)
    {
        this.classLoader = classLoader;
    }

    public List<FragmentGeneration> getFragments()
    {
        return fragments;
    }

    public List<BundleGeneration> getRequiredBundles()
    {
        return requiredBundles;
    }

    public URL getResource(String name)
    {
        return null;  //Todo change body of created methods use File | Settings | File Templates.
    }

    public ReadWriteLock getLock()
    {
        return lock;
    }

    public Enumeration<URL> getResources(String name)
    {
        return null;  //Todo change body of implemented methods use File | Settings | File Templates.
    }

    public Class<?> loadClass(String name)
    {
        return null;  //Todo change body of implemented methods use File | Settings | File Templates.
    }

    public boolean hasPermission(Object object)
    {
        return true;  //Todo change body of implemented methods use File | Settings | File Templates.
    }

    public void setNativeCodeDescriptions(SortedSet<NativeCodeDescription> nativeCodeDescriptions) throws BundleException
    {
        //Todo change body of implemented methods use File | Settings | File Templates.
    }

    @Override
    public String toString()
    {
        return "[" + getBundleId() + "]:" + Util.bundleStateToString(getState()) + " " + getSymbolicName() + " - " + getVersion();
    }
}
