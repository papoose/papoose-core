// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import java.util.Collections;
import java.util.Map;

import org.osgi.framework.Version;

import org.papoose.core.VersionRange;
import org.papoose.core.util.ToStringCreator;


/**
 *
 */
public class RequireDescription
{
    public final static VersionRange DEFAULT_VERSION_RANGE = new VersionRange(new Version(0, 0, 0), null, true, false);
    private final String symbolName;
    private final Map<String, Object> parameters;
    private volatile Visibility visibility = Visibility.PRIVATE;
    private volatile Resolution resolution = Resolution.MANDATORY;

    public RequireDescription(String symbolName, Map<String, Object> parameters)
    {
        this.symbolName = symbolName;
        this.parameters = Collections.unmodifiableMap(parameters);
    }

    public String getSymbolName()
    {
        return symbolName;
    }

    public Map<String, Object> getParameters()
    {
        return parameters;
    }

    public Visibility getVisibility()
    {
        return visibility;
    }

    void setVisibility(Visibility visibility)
    {
        this.visibility = visibility;
    }

    public Resolution getResolution()
    {
        return resolution;
    }

    void setResolution(Resolution resolution)
    {
        this.resolution = resolution;
    }

    @Override
    public String toString()
    {
        ToStringCreator creator = new ToStringCreator(this);

        creator.append("symbolicName", symbolName);
        creator.append("visibility", visibility);
        creator.append("resolution", resolution);

        return creator.toString();
    }
}
