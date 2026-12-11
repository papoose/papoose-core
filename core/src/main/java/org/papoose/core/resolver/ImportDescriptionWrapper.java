// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import org.papoose.core.descriptions.ImportDescription;
import org.papoose.core.descriptions.Resolution;

import java.util.Map;

/**
 * A wrapper that holds one package name of an import description. Two wrappers are equal when their
 * package names are equal.
 */
public class ImportDescriptionWrapper {
    private final String packageName;
    private final ImportDescription importDescription;

    /**
     * Creates a wrapper for one package name of an import description.
     *
     * @param packageName the name of the imported package
     * @param importDescription the import description that names the package
     */
    public ImportDescriptionWrapper(String packageName, ImportDescription importDescription) {
        assert packageName != null;
        assert importDescription != null;

        this.packageName = packageName;
        this.importDescription = importDescription;
    }

    /**
     * Returns the name of the imported package.
     *
     * @return the name of the imported package
     */
    public String getPackageName() {
        return packageName;
    }

    /**
     * Returns the parameters of the wrapped import description.
     *
     * @return the parameters of the wrapped import description
     */
    public Map<String, Object> getParameters() {
        return importDescription.getParameters();
    }

    /**
     * Returns the wrapped import description.
     *
     * @return the wrapped import description
     */
    public ImportDescription getImportDescription() {
        return importDescription;
    }

    @Override
    public String toString() {
        return packageName;
    }

    /**
     * Returns whether the resolution of the import description is mandatory.
     *
     * @return {@code true} if the resolution is {@link Resolution#MANDATORY}, {@code false}
     *     otherwise
     */
    public boolean isMandatory() {
        return importDescription.getResolution() == Resolution.MANDATORY;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ImportDescriptionWrapper)) {
            return false;
        }

        ImportDescriptionWrapper that = (ImportDescriptionWrapper) o;

        return packageName.equals(that.packageName);
    }

    @Override
    public int hashCode() {
        return packageName.hashCode();
    }
}
