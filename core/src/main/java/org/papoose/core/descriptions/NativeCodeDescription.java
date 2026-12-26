// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import org.osgi.framework.Version;
import org.papoose.core.VersionRange;
import org.papoose.core.util.ToStringCreator;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One clause of the {@code Bundle-NativeCode} header of a bundle.
 *
 * <p>The parameter map holds a list of values for each architected parameter that the clause has:
 * {@code osname}, {@code processor}, {@code language} and {@code selection-filter} give a list of
 * {@link String}, and {@code osversion} gives a list of {@link VersionRange}. Each list has the
 * values in header order.
 *
 * <p>The natural order puts a clause with a higher {@link #getOsVersion() osversion floor} first
 * and a clause without {@code osversion} last. For equal floors, a clause with a {@code language}
 * parameter comes before a clause without one. Then the lower ordinal comes first.
 */
public class NativeCodeDescription implements Comparable<NativeCodeDescription> {
    /**
     * The optional clause {@code *} of the header. It has no paths, no parameters and the ordinal
     * 0.
     */
    public static final NativeCodeDescription WILDCARD =
            new NativeCodeDescription(
                    Collections.<String>emptySet(), Collections.<String, Object>emptyMap(), 0);

    private final Set<String> paths;
    private final Map<String, Object> parameters;
    private final int ordinal;

    /**
     * Creates a description of one native code clause. The description keeps unmodifiable views of
     * the set and the map.
     *
     * @param paths the paths of the native libraries in the clause
     * @param parameters the parameters of the clause. The value of each architected parameter is a
     *     list, see the class description.
     * @param ordinal the position of the clause in the header
     */
    public NativeCodeDescription(Set<String> paths, Map<String, Object> parameters, int ordinal) {
        this.paths = Collections.unmodifiableSet(paths);
        this.parameters = Collections.unmodifiableMap(parameters);
        this.ordinal = ordinal;
    }

    /**
     * Returns the paths of the native libraries in this clause. The set iterates in header order
     * when the set given to the constructor does.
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
     * Returns the position of this clause in the header. The first clause has the ordinal 0.
     *
     * @return the ordinal
     */
    public int getOrdinal() {
        return ordinal;
    }

    /**
     * Returns the values of the {@code osname} parameter.
     *
     * @return the values in header order, or an empty list
     */
    public List<String> getOsNames() {
        return values("osname");
    }

    /**
     * Returns the values of the {@code processor} parameter.
     *
     * @return the values in header order, or an empty list
     */
    public List<String> getProcessors() {
        return values("processor");
    }

    /**
     * Returns the version ranges of the {@code osversion} parameter.
     *
     * @return the ranges in header order, or an empty list
     */
    public List<VersionRange> getOsVersionRanges() {
        return values("osversion");
    }

    /**
     * Returns the values of the {@code language} parameter.
     *
     * @return the values in header order, or an empty list
     */
    public List<String> getLanguages() {
        return values("language");
    }

    /**
     * Returns the values of the {@code selection-filter} parameter. The values are not parsed.
     *
     * @return the values in header order, or an empty list
     */
    public List<String> getSelectionFilters() {
        return values("selection-filter");
    }

    /**
     * Returns the floor of the {@code osversion} parameter. If the parameter has more than one
     * range, the method returns the lowest start version of the ranges.
     *
     * @return the floor, or {@code null} if the clause has no {@code osversion} parameter
     */
    public Version getOsVersion() {
        Version result = null;

        for (VersionRange range : getOsVersionRanges()) {
            Version start = range.getStart();
            if (result == null || start.compareTo(result) < 0) {
                result = start;
            }
        }

        return result;
    }

    /**
     * Returns the first value of the {@code language} parameter.
     *
     * @return the first value, or {@code null} if the clause has no {@code language} parameter
     */
    public String getLanguage() {
        List<String> languages = getLanguages();

        return languages.isEmpty() ? null : languages.get(0);
    }

    @SuppressWarnings("unchecked")
    private <T> List<T> values(String name) {
        List<T> result = (List<T>) parameters.get(name);

        return result == null ? Collections.<T>emptyList() : result;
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
        Version floor = getOsVersion();
        Version thatFloor = that.getOsVersion();
        int result;

        if (floor != null && thatFloor != null) {
            result = thatFloor.compareTo(floor);
        } else if (floor != null) {
            result = -1;
        } else if (thatFloor != null) {
            result = 1;
        } else {
            result = 0;
        }

        if (result == 0) {
            boolean language = !getLanguages().isEmpty();
            boolean thatLanguage = !that.getLanguages().isEmpty();
            if (language != thatLanguage) {
                result = language ? -1 : 1;
            }
        }

        if (result == 0) {
            result = Integer.compare(ordinal, that.ordinal);
        }

        return result;
    }

    @Override
    public String toString() {
        ToStringCreator creator = new ToStringCreator(this);

        creator.append("paths", paths);
        creator.append("parameters", parameters);
        creator.append("ordinal", ordinal);

        return creator.toString();
    }
}
