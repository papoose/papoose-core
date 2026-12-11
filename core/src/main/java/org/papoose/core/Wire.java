// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.util.Util;

/**
 * A wire from a package name to the bundle generation that exports the package. The export
 * description of the wire controls which classes and resources of the package the wire accepts.
 */
public class Wire {
    private final String packageName;
    private final ExportDescription exportDescription;
    private final BundleGeneration bundleGeneration;

    /**
     * Construct an instance of Wire
     *
     * @param packageName the package that this wire exports
     * @param exportDescription the export description used for this wire
     * @param bundleGeneration the bundle that provides this package
     */
    public Wire(
            String packageName,
            ExportDescription exportDescription,
            BundleGeneration bundleGeneration) {
        assert packageName != null;
        assert exportDescription != null;
        assert bundleGeneration != null;

        this.packageName = packageName;
        this.exportDescription = exportDescription;
        this.bundleGeneration = bundleGeneration;
    }

    /**
     * Returns the name of the package of this wire.
     *
     * @return the name of the package of this wire
     */
    public String getPackageName() {
        return packageName;
    }

    /**
     * Returns the export description of this wire.
     *
     * @return the export description of this wire
     */
    public ExportDescription getExportDescription() {
        return exportDescription;
    }

    /**
     * Returns the bundle generation that provides the package.
     *
     * @return the bundle generation that provides the package
     */
    public BundleGeneration getBundleGeneration() {
        return bundleGeneration;
    }

    /**
     * Returns the class loader of the bundle generation that provides the package.
     *
     * @return the class loader of the bundle generation
     */
    public BundleClassLoader getBundleClassLoader() {
        return bundleGeneration.getClassLoader();
    }

    /**
     * Check if the resource name passes the class/resource filtering for the wire.
     *
     * @param resource the resource name to be tested
     * @return the results of the test
     */
    public boolean validFor(String resource) {
        int packageIndex = resource.lastIndexOf('/');
        packageIndex = (packageIndex < 0 ? 0 : packageIndex);
        String packageName = resource.substring(0, packageIndex).replace('/', '.');
        resource = resource.substring(Math.min(resource.length(), packageIndex + 1));

        if (this.packageName.equals(packageName)) {
            boolean matched = exportDescription.getInclude().isEmpty();
            for (String[] include : exportDescription.getInclude()) {
                if (Util.match(include, resource)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return false;
            }

            for (String[] exclude : exportDescription.getExclude()) {
                if (Util.match(exclude, resource)) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    @Override
    public String toString() {
        return packageName + " " + exportDescription + " " + bundleGeneration.getBundleId();
    }
}
