// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import java.util.Collections;
import java.util.Map;

import org.osgi.framework.Version;

import org.papoose.core.VersionRange;
import org.papoose.core.util.ToStringCreator;


/**
 * One entry of the {@code Require-Bundle} header of a bundle.
 */
public class RequireDescription
{
    /**
     * The default version range. This range starts at version 0.0.0, includes version 0.0.0, and has no end version.
     */
    public final static VersionRange DEFAULT_VERSION_RANGE = new VersionRange(new Version(0, 0, 0), null, true, false);
    private final String symbolName;
    private final Map<String, Object> parameters;
    private volatile Visibility visibility = Visibility.PRIVATE;
    private volatile Resolution resolution = Resolution.MANDATORY;

    /**
     * Creates a description of one required bundle entry.
     * The description keeps an unmodifiable view of the map.
     * The visibility starts as {@link Visibility#PRIVATE}.
     * The resolution starts as {@link Resolution#MANDATORY}.
     *
     * @param symbolName the symbolic name of the required bundle
     * @param parameters the parameters of the entry
     */
    public RequireDescription(String symbolName, Map<String, Object> parameters)
    {
        this.symbolName = symbolName;
        this.parameters = Collections.unmodifiableMap(parameters);
    }

    /**
     * Returns the symbolic name of the required bundle.
     *
     * @return the symbolic name of the required bundle
     */
    public String getSymbolName()
    {
        return symbolName;
    }

    /**
     * Returns the parameters of this entry.
     *
     * @return an unmodifiable map of parameter names to values
     */
    public Map<String, Object> getParameters()
    {
        return parameters;
    }

    /**
     * Returns the visibility of the required bundle.
     *
     * @return the visibility of the required bundle
     */
    public Visibility getVisibility()
    {
        return visibility;
    }

    void setVisibility(Visibility visibility)
    {
        this.visibility = visibility;
    }

    /**
     * Returns the resolution of the required bundle.
     *
     * @return the resolution of the required bundle
     */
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
