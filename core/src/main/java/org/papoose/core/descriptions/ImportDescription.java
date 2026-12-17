// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import org.osgi.framework.Version;
import org.papoose.core.VersionRange;

import java.util.Collections;
import java.util.Map;
import java.util.Set;

/** One entry of the {@code Import-Package} header of a bundle. */
public class ImportDescription {
    /**
     * The default version range. This range starts at version 0.0.0, includes version 0.0.0, and
     * has no end version.
     */
    public static final VersionRange DEFAULT_VERSION_RANGE =
            new VersionRange(new Version(0, 0, 0), null, true, false);

    private final Set<String> packageNames;
    private final Map<String, Object> parameters;
    private final Set<String> declaredAttributes;
    private Resolution resolution = Resolution.MANDATORY;

    /**
     * Creates a description of one package import entry. The description keeps unmodifiable views
     * of the set and the map. The resolution starts as {@link Resolution#MANDATORY}. Each key of
     * the parameters is a declared attribute.
     *
     * @param packageNames the names of the imported packages
     * @param parameters the parameters of the entry
     */
    public ImportDescription(Set<String> packageNames, Map<String, Object> parameters) {
        this(packageNames, parameters, keysOf(parameters));
    }

    private static Set<String> keysOf(Map<String, Object> parameters) {
        assert parameters != null;

        return parameters.keySet();
    }

    /**
     * Creates a description of one package import entry. The description keeps unmodifiable views
     * of the sets and the map. The resolution starts as {@link Resolution#MANDATORY}.
     *
     * @param packageNames the names of the imported packages
     * @param parameters the parameters of the entry
     * @param declaredAttributes the names of the attributes that the entry specifies. A default
     *     value that the framework adds to the parameters is not a declared attribute.
     */
    public ImportDescription(
            Set<String> packageNames,
            Map<String, Object> parameters,
            Set<String> declaredAttributes) {
        assert packageNames != null;
        assert parameters != null;
        assert declaredAttributes != null;

        this.packageNames = Collections.unmodifiableSet(packageNames);
        this.parameters = Collections.unmodifiableMap(parameters);
        this.declaredAttributes = Collections.unmodifiableSet(declaredAttributes);
    }

    /**
     * Returns the names of the imported packages.
     *
     * @return an unmodifiable set of package names
     */
    public Set<String> getPackageNames() {
        return packageNames;
    }

    /**
     * Returns the parameters of this entry.
     *
     * @return an unmodifiable map of parameter names to values
     */
    public Map<String, Object> getParameters() {
        return parameters;
    }

    /**
     * Returns the names of the attributes that this entry specifies.
     *
     * @return an unmodifiable set of attribute names
     */
    public Set<String> getDeclaredAttributes() {
        return declaredAttributes;
    }

    /**
     * Returns the resolution of this import.
     *
     * @return the resolution of this import
     */
    public Resolution getResolution() {
        return resolution;
    }

    void setResolution(Resolution resolution) {
        this.resolution = resolution;
    }

    @Override
    @SuppressWarnings({"SimplifiableIfStatement"})
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ImportDescription)) {
            return false;
        }

        ImportDescription that = (ImportDescription) o;

        if (!packageNames.equals(that.packageNames)) {
            return false;
        }
        if (!parameters.equals(that.parameters)) {
            return false;
        }
        return resolution == that.resolution;
    }

    @Override
    public int hashCode() {
        int result = packageNames.hashCode();
        result = 31 * result + parameters.hashCode();
        result = 31 * result + resolution.hashCode();
        return result;
    }

    @Override
    public String toString() {
        StringBuilder builder = new StringBuilder();

        for (String pkg : packageNames) {
            if (builder.length() > 0) {
                builder.append(";");
            }
            builder.append(pkg);
        }
        builder.append(";resolution:=");
        builder.append(resolution);
        if (!parameters.isEmpty()) {
            for (Map.Entry<String, Object> entry : parameters.entrySet()) {
                builder.append(";");
                builder.append(entry.getKey());
                builder.append("=");
                builder.append(entry.getValue());
            }
        }

        return builder.toString();
    }
}
