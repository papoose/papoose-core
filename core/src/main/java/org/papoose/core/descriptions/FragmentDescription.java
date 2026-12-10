// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import java.util.Collections;
import java.util.Map;

import org.osgi.framework.Version;

import org.papoose.core.VersionRange;


/**
 * The {@code Fragment-Host} header of a fragment bundle.
 */
public class FragmentDescription
{
    /**
     * The default version range. This range starts at version 0.0.0, includes version 0.0.0, and has no end version.
     */
    public final static VersionRange DEFAULT_VERSION_RANGE = new VersionRange(new Version(0, 0, 0), null, true, false);
    private final String symbolName;
    private final Map<String, Object> parameters;
    private Extension extension;
    private VersionRange versionRange;

    /**
     * Creates a description of a fragment host.
     * The description keeps an unmodifiable view of the map.
     *
     * @param symbolName the symbolic name of the host bundle
     * @param parameters the parameters of the header
     */
    public FragmentDescription(String symbolName, Map<String, Object> parameters)
    {
        this.symbolName = symbolName;
        this.parameters = Collections.unmodifiableMap(parameters);
    }

    /**
     * Returns the symbolic name of the host bundle.
     *
     * @return the symbolic name of the host bundle
     */
    public String getSymbolName()
    {
        return symbolName;
    }

    /**
     * Returns the parameters of the header.
     *
     * @return an unmodifiable map of parameter names to values
     */
    public Map<String, Object> getParameters()
    {
        return parameters;
    }

    /**
     * Returns the extension type of the fragment.
     *
     * @return the extension type, or {@code null} if no extension type is set
     */
    public Extension getExtension()
    {
        return extension;
    }

    /**
     * Sets the extension type of the fragment.
     *
     * @param extension the extension type
     */
    public void setExtension(Extension extension)
    {
        this.extension = extension;
    }

    /**
     * Returns the version range of the host bundle.
     *
     * @return the version range, or {@code null} if no version range is set
     */
    public VersionRange getVersionRange()
    {
        return versionRange;
    }

    /**
     * Sets the version range of the host bundle.
     *
     * @param versionRange the version range of the host bundle
     */
    public void setVersionRange(VersionRange versionRange)
    {
        this.versionRange = versionRange;
    }
}
