// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Bundle;
import org.osgi.framework.Version;
import org.osgi.service.packageadmin.ExportedPackage;

/**
 * An exported package of one resolved bundle generation. The object reads the state of the
 * framework at each call, and it does not keep a copy of the exporting bundle or the importing
 * bundles.
 *
 * <p>The object is stale when the bundle manager no longer holds the bundle of the exporting
 * generation, or when the exporting generation no longer has the class loader that it had when the
 * object was made. A refresh or an uninstall of an unused bundle makes the object stale.
 *
 * <p>The object has no lock. Bundles cannot lock the framework through it.
 */
public class ExportedPackageImpl implements ExportedPackage, Comparable<ExportedPackageImpl> {
    private final BundleManager manager;
    private final BundleGeneration generation;
    private final BundleClassLoader classLoader;
    private final String name;
    private final Version version;

    /**
     * Makes an exported package of a resolved bundle generation.
     *
     * @param manager the bundle manager of the framework
     * @param generation the resolved generation that exports the package
     * @param name the name of the package
     * @param version the version of the package. Must not be {@code null}.
     */
    ExportedPackageImpl(
            BundleManager manager, BundleGeneration generation, String name, Version version) {
        assert manager != null;
        assert generation != null;
        assert generation.getClassLoader() != null;
        assert name != null;
        assert version != null;

        this.manager = manager;
        this.generation = generation;
        this.classLoader = generation.getClassLoader();
        this.name = name;
        this.version = version;
    }

    /** {@inheritDoc} */
    public String getName() {
        return name;
    }

    /**
     * Returns the bundle of the exporting generation.
     *
     * @return the exporting bundle, or {@code null} if this object is stale
     */
    public Bundle getExportingBundle() {
        if (isStale()) {
            return null;
        }

        return generation.getBundleController();
    }

    /**
     * Returns the bundles that are wired to this package now. A bundle is wired to the package if
     * one of its generations imports the package from the exporting generation, or requires the
     * exporting generation through {@code Require-Bundle}.
     *
     * @return a new array of the importing bundles, empty if no bundle is wired, or {@code null} if
     *     this object is stale
     */
    public Bundle[] getImportingBundles() {
        if (isStale()) {
            return null;
        }

        return PackageAdminImpl.collectImportingBundles(manager, generation, name);
    }

    /** {@inheritDoc} */
    @Deprecated
    public String getSpecificationVersion() {
        return version.toString();
    }

    /** {@inheritDoc} */
    public Version getVersion() {
        return version;
    }

    /**
     * Returns {@code true} if a refresh will remove this package. That is so if this object is
     * stale, if the exporting generation is not the current generation of its bundle, or if the
     * bundle is uninstalled.
     *
     * @return {@code true} if the package will be removed at the next refresh
     */
    public boolean isRemovalPending() {
        if (isStale()) {
            return true;
        }

        BundleController bundle = generation.getBundleController();

        return bundle.getCurrentGeneration() != generation
                || generation.getState() == Bundle.UNINSTALLED;
    }

    /** {@inheritDoc} */
    public int compareTo(ExportedPackageImpl o) {
        Version myVersion = version == null ? VersionRange.DEFAULT_VERSION : version;
        Version theirVersion = o.version == null ? VersionRange.DEFAULT_VERSION : o.version;
        return myVersion.compareTo(theirVersion);
    }

    /**
     * Returns {@code true} if the other object is an exported package with the same name and
     * version from the same exporting generation.
     *
     * @param o the other object
     * @return {@code true} if the objects are equal
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        ExportedPackageImpl that = (ExportedPackageImpl) o;

        return generation == that.generation
                && name.equals(that.name)
                && version.equals(that.version);
    }

    /** {@inheritDoc} */
    @Override
    public int hashCode() {
        int result;
        result = name.hashCode();
        result = 31 * result + version.hashCode();
        result = 31 * result + System.identityHashCode(generation);
        return result;
    }

    /** {@inheritDoc} */
    @Override
    public String toString() {
        return "(ExportedPackageImpl name: "
                + name
                + " version: "
                + version
                + " "
                + (isStale() ? "stale" : generation)
                + ")";
    }

    private boolean isStale() {
        BundleController bundle = manager.getBundle(generation.getBundleId());

        return bundle != generation.getBundleController()
                || generation.getClassLoader() != classLoader;
    }
}
