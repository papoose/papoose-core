// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import java.util.Collections;
import java.util.Map;

import org.osgi.framework.Version;

import org.papoose.core.VersionRange;


/**
 *
 */
public class FragmentDescription
{
    public final static VersionRange DEFAULT_VERSION_RANGE = new VersionRange(new Version(0, 0, 0), null, true, false);
    private final String symbolName;
    private final Map<String, Object> parameters;
    private Extension extension;
    private VersionRange versionRange;

    public FragmentDescription(String symbolName, Map<String, Object> parameters)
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

    public Extension getExtension()
    {
        return extension;
    }

    public void setExtension(Extension extension)
    {
        this.extension = extension;
    }

    public VersionRange getVersionRange()
    {
        return versionRange;
    }

    public void setVersionRange(VersionRange versionRange)
    {
        this.versionRange = versionRange;
    }
}
