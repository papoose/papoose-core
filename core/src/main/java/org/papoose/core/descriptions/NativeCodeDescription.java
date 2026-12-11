// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import org.osgi.framework.Version;
import org.papoose.core.util.ToStringCreator;

import java.util.Collections;
import java.util.Map;
import java.util.Set;

/**
 * One clause of the {@code Bundle-NativeCode} header of a bundle. The natural order compares the
 * operating system version, then the language, then the ordinal.
 */
public class NativeCodeDescription implements Comparable<NativeCodeDescription> {
    /** A description with no paths, no parameters, and the ordinal 0. */
    public static final NativeCodeDescription WILDCARD =
            new NativeCodeDescription(
                    Collections.<String>emptySet(), Collections.<String, Object>emptyMap(), 0);

    private final Set<String> paths;
    private final Map<String, Object> parameters;
    private final int ordinal;
    private transient Version osVersion;
    private transient String language;

    /**
     * Creates a description of one native code clause. The description keeps unmodifiable views of
     * the set and the map.
     *
     * @param paths the paths of the native libraries in the clause
     * @param parameters the parameters of the clause
     * @param ordinal the position of the clause in the header
     */
    public NativeCodeDescription(Set<String> paths, Map<String, Object> parameters, int ordinal) {
        this.paths = Collections.unmodifiableSet(paths);
        this.parameters = Collections.unmodifiableMap(parameters);
        this.ordinal = ordinal;
    }

    /**
     * Returns the paths of the native libraries in this clause.
     *
     * @return an unmodifiable set of paths
     */
    public Set<String> getPaths() {
        return paths;
    }

    /**
     * Returns the parameters of this clause.
     *
     * @return an unmodifiable map of parameter names to values
     */
    public Map<String, Object> getParameters() {
        return parameters;
    }

    /**
     * Returns the operating system version that the {@code osversion} parameter gives.
     *
     * @return the operating system version, or {@code null} if the parameter value is not a valid
     *     version
     */
    @SuppressWarnings({"EmptyCatchBlock"})
    public Version getOsVersion() {
        if (osVersion == null) {
            try {
                osVersion = Version.parseVersion((String) parameters.get("osversion"));
            } catch (IllegalArgumentException doNothing) {
                // The osversion parameter is not a valid version. The OS version stays null.
            }
        }
        return osVersion;
    }

    /**
     * Returns the value of the {@code language} parameter.
     *
     * @return the value of the {@code language} parameter, or {@code null} if the parameter is not
     *     set
     */
    public String getLanguage() {
        if (language == null) {
            language = (String) parameters.get("language");
        }
        return language;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        NativeCodeDescription that = (NativeCodeDescription) o;

        return parameters.equals(that.parameters) && paths.equals(that.paths);
    }

    @Override
    public int hashCode() {
        int result = paths.hashCode();
        result = 31 * result + parameters.hashCode();
        return result;
    }

    @Override
    public int compareTo(NativeCodeDescription that) {
        int result = 0;

        if (getOsVersion() != null && that.getOsVersion() != null) {
            result = getOsVersion().compareTo(that.getOsVersion());
        }
        if (result == 0 && getLanguage() != null && that.getLanguage() != null) {
            result = getLanguage().compareTo(that.getLanguage());
        }
        if (result == 0) {
            result = ordinal - that.ordinal;
        }
        return result;
    }

    @Override
    public String toString() {
        ToStringCreator creator = new ToStringCreator(this);

        creator.append("paths", paths);
        creator.append("parameters", parameters);
        creator.append("ordinal", ordinal);
        creator.append("osVersion", getOsVersion());
        creator.append("language", getLanguage());

        return creator.toString();
    }
}
