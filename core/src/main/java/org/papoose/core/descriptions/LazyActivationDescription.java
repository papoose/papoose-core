// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/** The {@code Bundle-ActivationPolicy} header of a bundle. */
public class LazyActivationDescription {
    private final boolean lazyActivation;
    private Set<String> include = Collections.emptySet();
    private Set<String> exclude = Collections.emptySet();

    /**
     * Creates a description of an activation policy. The include and exclude sets start empty.
     *
     * @param lazyActivation {@code true} for the lazy activation policy
     */
    public LazyActivationDescription(boolean lazyActivation) {
        this.lazyActivation = lazyActivation;
    }

    /**
     * Returns whether the activation policy is lazy.
     *
     * @return {@code true} if the activation policy is lazy
     */
    public boolean isLazyActivation() {
        return lazyActivation;
    }

    /**
     * Returns the package names of the {@code include} directive.
     *
     * @return an unmodifiable set of the package names of the {@code include} directive
     */
    public Set<String> getInclude() {
        return include;
    }

    /**
     * Sets the package names of the {@code include} directive. The description keeps a copy of the
     * set.
     *
     * @param include the package names of the {@code include} directive
     */
    public void setInclude(Set<String> include) {
        this.include = Collections.unmodifiableSet(new LinkedHashSet<>(include));
    }

    /**
     * Returns the package names of the {@code exclude} directive.
     *
     * @return an unmodifiable set of the package names of the {@code exclude} directive
     */
    public Set<String> getExclude() {
        return exclude;
    }

    /**
     * Sets the package names of the {@code exclude} directive. The description keeps a copy of the
     * set.
     *
     * @param exclude the package names of the {@code exclude} directive
     */
    public void setExclude(Set<String> exclude) {
        this.exclude = Collections.unmodifiableSet(new LinkedHashSet<>(exclude));
    }

    /**
     * Returns whether a class load from a package triggers the lazy activation. An empty include
     * set includes all packages of the bundle. A package in the exclude set is never a trigger,
     * also if the include set contains it.
     *
     * @param packageName the name of the package, or an empty string for the default package
     * @return {@code true} if the include set is empty or contains the package, and the exclude set
     *     does not contain the package
     */
    public boolean isTrigger(String packageName) {
        if (exclude.contains(packageName)) {
            return false;
        }

        return include.isEmpty() || include.contains(packageName);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        LazyActivationDescription that = (LazyActivationDescription) o;

        if (lazyActivation != that.lazyActivation) {
            return false;
        }
        if (exclude != null ? !exclude.equals(that.exclude) : that.exclude != null) {
            return false;
        }
        return !(include != null ? !include.equals(that.include) : that.include != null);
    }

    @Override
    public int hashCode() {
        int result = (lazyActivation ? 1 : 0);
        result = 31 * result + (include != null ? include.hashCode() : 0);
        result = 31 * result + (exclude != null ? exclude.hashCode() : 0);
        return result;
    }

    @Override
    public String toString() {
        return (lazyActivation ? "LAZY" : "EAGER");
    }
}
