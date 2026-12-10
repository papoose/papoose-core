// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import java.util.Collections;
import java.util.Map;
import java.util.Set;

import org.osgi.framework.Version;

import org.papoose.core.VersionRange;


/**
 *
 */
public class DynamicDescription
{
    public final static VersionRange DEFAULT_VERSION_RANGE = new VersionRange(new Version(0, 0, 0), null, true, false);
    private final Set<String> packagePatterns;
    private final Map<String, Object> parameters;

    public DynamicDescription(Set<String> packagePatterns, Map<String, Object> parameters)
    {
        this.packagePatterns = Collections.unmodifiableSet(packagePatterns);
        this.parameters = Collections.unmodifiableMap(parameters);
    }

    public Set<String> getPackagePatterns()
    {
        return packagePatterns;
    }

    public Map<String, Object> getParameters()
    {
        return parameters;
    }
}
