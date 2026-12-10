// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import java.util.Collections;
import java.util.Set;


/**
 *
 */
public class LazyActivationDescription
{
    private final boolean lazyActivation;
    private Set<String> include = Collections.emptySet();
    private Set<String> exclude = Collections.emptySet();

    public LazyActivationDescription(boolean lazyActivation)
    {
        this.lazyActivation = lazyActivation;
    }

    public boolean isLazyActivation()
    {
        return lazyActivation;
    }

    public Set<String> getInclude()
    {
        return include;
    }

    public void setInclude(Set<String> include)
    {
        this.include = include;
    }

    public Set<String> getExclude()
    {
        return exclude;
    }

    public void setExclude(Set<String> exclude)
    {
        this.exclude = exclude;
    }

    @Override
    public boolean equals(Object o)
    {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;

        LazyActivationDescription that = (LazyActivationDescription) o;

        if (lazyActivation != that.lazyActivation) return false;
        if (exclude != null ? !exclude.equals(that.exclude) : that.exclude != null) return false;
        return !(include != null ? !include.equals(that.include) : that.include != null);
    }

    @Override
    public int hashCode()
    {
        int result = (lazyActivation ? 1 : 0);
        result = 31 * result + (include != null ? include.hashCode() : 0);
        result = 31 * result + (exclude != null ? exclude.hashCode() : 0);
        return result;
    }

    @Override
    public String toString()
    {
        return (lazyActivation ? "LAZY" : "EAGER");
    }
}
