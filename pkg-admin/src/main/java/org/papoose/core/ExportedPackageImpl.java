// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Bundle;
import org.osgi.framework.Version;
import org.osgi.service.packageadmin.ExportedPackage;


/**
 * {@inheritDoc}
 *
 * <p>Developer's notes: This class' thread safety is protected by an internal
 * monitor instead of "this" so that bundles that obtain an instance of this
 * class cannot inadvertently, or maliciously, lock this object and hence lock
 * the framework.
 */
public class ExportedPackageImpl implements ExportedPackage, Comparable<ExportedPackageImpl>
{
    private final Object monitor = new Object();
    private final String name;
    private final Version version;
    private Bundle exportingBundle;
    private Bundle[] importingBundles;

    /**
     * {@inheritDoc}
     *
     * <p>Developer's notes: The spec states that the version can be null.
     * However, I just don't see how this can happen since there's always a
     * default value which I proceed to set when the bundle is loaded.
     *
     * @param name             the name of the package
     * @param version          the version of the package
     * @param exportingBundle  the bundle that exports the package
     * @param importingBundles the bundles that import the package
     */
    public ExportedPackageImpl(String name, Version version, Bundle exportingBundle, Bundle[] importingBundles)
    {
        assert name != null;
        assert version != null;
        assert exportingBundle != null;
        assert importingBundles != null;

        this.name = name;
        this.version = version;
        this.exportingBundle = exportingBundle;
        this.importingBundles = importingBundles;
    }

    /**
     * {@inheritDoc}
     */
    public String getName()
    {
        return name;
    }

    /**
     * {@inheritDoc}
     */
    public Bundle getExportingBundle()
    {
        synchronized (monitor)
        {
            return exportingBundle;
        }
    }

    /**
     * {@inheritDoc}
     */
    public Bundle[] getImportingBundles()
    {
        synchronized (monitor)
        {
            Bundle[] result = null;
            if (importingBundles != null)
            {
                result = new Bundle[importingBundles.length];
                System.arraycopy(importingBundles, 0, result, 0, result.length);
            }
            return result;
        }
    }

    /**
     * {@inheritDoc}
     */
    @Deprecated
    public String getSpecificationVersion()
    {
        return version.toString();
    }

    /**
     * {@inheritDoc}
     */
    public Version getVersion()
    {
        return version;
    }

    /**
     * {@inheritDoc}
     */
    public boolean isRemovalPending()
    {
        synchronized (monitor)
        {
            return exportingBundle == null;
        }
    }


    /**
     * {@inheritDoc}
     */
    public int compareTo(ExportedPackageImpl o)
    {
        Version myVersion = version == null ? VersionRange.DEFAULT_VERSION : version;
        Version theirVersion = o.version == null ? VersionRange.DEFAULT_VERSION : o.version;
        return myVersion.compareTo(theirVersion);
    }

    /**
     * Method used by <code>PackageAdminImpl</code> to clear this object to
     * indicate that the bundle reference has become stale.
     */
    void clear()
    {
        synchronized (monitor)
        {
            exportingBundle = null;
            importingBundles = null;
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean equals(Object o)
    {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;

        ExportedPackageImpl that = (ExportedPackageImpl) o;

        return name.equals(that.name) && version.equals(that.version);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int hashCode()
    {
        int result;
        result = name.hashCode();
        result = 31 * result + version.hashCode();
        return result;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String toString()
    {
        synchronized (monitor)
        {
            return "(ExportedPackageImpl name: " + name + " version: " + version + (exportingBundle != null ? exportingBundle + " " + importingBundles.length + " importing bundles" : " stale") + ")";
        }
    }
}
