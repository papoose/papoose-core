// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import org.osgi.framework.Version;
import org.papoose.core.util.Util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/** TODO: Make immutable */
public class ExportDescription {
    /** The default version of an exported package, which is 0.0.0. */
    public static final Version DEFAULT_VERSION = new Version(0, 0, 0);

    private final Set<String> packageNames;
    private final Map<String, Object> parameters;
    private Set<String> uses = Collections.emptySet();
    private List<String> mandatory = Collections.emptyList();
    private List<String[]> include = Collections.emptyList();
    private List<String[]> exclude = Collections.emptyList();
    private final AtomicInteger referenceCount = new AtomicInteger();

    /**
     * Creates a description of one package export entry. The description keeps unmodifiable views
     * of the set and the map.
     *
     * @param packageNames the names of the exported packages
     * @param parameters the parameters of the entry
     * @throws IllegalArgumentException if {@code packageNames} or {@code parameters} is {@code
     *     null}
     */
    public ExportDescription(Set<String> packageNames, Map<String, Object> parameters) {
        if (packageNames == null) {
            throw new IllegalArgumentException("Package names cannot be null");
        }
        if (parameters == null) {
            throw new IllegalArgumentException("Parameters cannot be null");
        }

        this.packageNames = Collections.unmodifiableSet(packageNames);
        this.parameters = Collections.unmodifiableMap(parameters);
    }

    /**
     * Returns the names of the exported packages.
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
     * Returns the package names of the {@code uses} directive.
     *
     * @return an unmodifiable set of the package names of the {@code uses} directive
     */
    public Set<String> getUses() {
        return uses;
    }

    void setUses(Set<String> uses) {
        this.uses = Collections.unmodifiableSet(new LinkedHashSet<>(uses));
    }

    /**
     * Returns the attribute names of the {@code mandatory} directive.
     *
     * @return an unmodifiable list of the attribute names of the {@code mandatory} directive
     */
    public List<String> getMandatory() {
        return mandatory;
    }

    void setMandatory(List<String> mandatory) {
        this.mandatory = Collections.unmodifiableList(new ArrayList<>(mandatory));
    }

    /**
     * Returns the class name patterns of the {@code include} directive. Each pattern is an array of
     * parts. An empty part marks the position of a {@code *} wildcard.
     *
     * @return an unmodifiable list of the class name patterns of the {@code include} directive
     */
    public List<String[]> getInclude() {
        return include;
    }

    /**
     * Sets the class name patterns of the {@code include} directive. The description keeps a copy
     * of the list.
     *
     * @param include the class name patterns of the {@code include} directive
     */
    public void setInclude(List<String[]> include) {
        this.include = Collections.unmodifiableList(new ArrayList<>(include));
    }

    /**
     * Returns the class name patterns of the {@code exclude} directive. Each pattern is an array of
     * parts. An empty part marks the position of a {@code *} wildcard.
     *
     * @return an unmodifiable list of the class name patterns of the {@code exclude} directive
     */
    public List<String[]> getExclude() {
        return exclude;
    }

    /**
     * Sets the class name patterns of the {@code exclude} directive. The description keeps a copy
     * of the list.
     *
     * @param exclude the class name patterns of the {@code exclude} directive
     */
    public void setExclude(List<String[]> exclude) {
        this.exclude = Collections.unmodifiableList(new ArrayList<>(exclude));
    }

    /** Adds one to the reference count of this export. */
    public void incrementReferenceCount() {
        referenceCount.incrementAndGet();
    }

    /** Subtracts one from the reference count of this export. */
    public void decrementReferenceCount() {
        referenceCount.decrementAndGet();
    }

    /**
     * Returns the reference count of this export.
     *
     * @return the reference count of this export
     */
    public int getReferenceCount() {
        return referenceCount.get();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        ExportDescription that = (ExportDescription) o;

        if (referenceCount.get() != that.referenceCount.get()) {
            return false;
        }
        if (exclude != null ? !exclude.equals(that.exclude) : that.exclude != null) {
            return false;
        }
        if (include != null ? !include.equals(that.include) : that.include != null) {
            return false;
        }
        if (mandatory != null ? !mandatory.equals(that.mandatory) : that.mandatory != null) {
            return false;
        }
        if (!packageNames.equals(that.packageNames)) {
            return false;
        }
        if (!parameters.equals(that.parameters)) {
            return false;
        }
        return !(uses != null ? !uses.equals(that.uses) : that.uses != null);
    }

    @Override
    public int hashCode() {
        int result = packageNames.hashCode();
        result = 31 * result + parameters.hashCode();
        result = 31 * result + (uses != null ? uses.hashCode() : 0);
        result = 31 * result + (mandatory != null ? mandatory.hashCode() : 0);
        result = 31 * result + (include != null ? include.hashCode() : 0);
        result = 31 * result + (exclude != null ? exclude.hashCode() : 0);
        result = 31 * result + referenceCount.get();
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
        if (!uses.isEmpty()) {
            int count = 0;
            builder.append(";uses:=");
            for (String name : uses) {
                if (count++ > 0) {
                    builder.append(",");
                }
                builder.append(name);
            }
        }
        if (!mandatory.isEmpty()) {
            int count = 0;
            builder.append(";mandatory:=");
            if (mandatory.size() > 1) {
                builder.append("\"");
            }
            for (String name : mandatory) {
                if (count++ > 0) {
                    builder.append(",");
                }
                builder.append(name);
            }
            if (mandatory.size() > 1) {
                builder.append("\"");
            }
        }
        if (!include.isEmpty()) {
            int count = 0;
            builder.append(";include:=");
            if (include.size() > 1) {
                builder.append("\"");
            }
            for (String[] name : include) {
                if (count++ > 0) {
                    builder.append(",");
                }
                builder.append(Util.encodeName(name));
            }
            if (include.size() > 1) {
                builder.append("\"");
            }
        }
        if (!exclude.isEmpty()) {
            int count = 0;
            builder.append(";exclude:=");
            if (exclude.size() > 1) {
                builder.append("\"");
            }
            for (String[] name : exclude) {
                if (count++ > 0) {
                    builder.append(",");
                }
                builder.append(Util.encodeName(name));
            }
            if (exclude.size() > 1) {
                builder.append("\"");
            }
        }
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
