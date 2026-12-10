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
public class ImportDescription
{
    public final static VersionRange DEFAULT_VERSION_RANGE = new VersionRange(new Version(0, 0, 0), null, true, false);
    private final Set<String> packageNames;
    private final Map<String, Object> parameters;
    private Resolution resolution = Resolution.MANDATORY;

    public ImportDescription(Set<String> packageNames, Map<String, Object> parameters)
    {
        assert packageNames != null;
        assert parameters != null;

        this.packageNames = Collections.unmodifiableSet(packageNames);
        this.parameters = Collections.unmodifiableMap(parameters);
    }

    public Set<String> getPackageNames()
    {
        return packageNames;
    }

    public Map<String, Object> getParameters()
    {
        return parameters;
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
    @SuppressWarnings({ "SimplifiableIfStatement" })
    public boolean equals(Object o)
    {
        if (this == o) return true;
        if (!(o instanceof ImportDescription)) return false;

        ImportDescription that = (ImportDescription) o;

        if (!packageNames.equals(that.packageNames)) return false;
        if (!parameters.equals(that.parameters)) return false;
        return resolution == that.resolution;
    }

    @Override
    public int hashCode()
    {
        int result = packageNames.hashCode();
        result = 31 * result + parameters.hashCode();
        result = 31 * result + resolution.hashCode();
        return result;
    }

    public String toString()
    {
        StringBuilder builder = new StringBuilder();

        for (String pkg : packageNames)
        {
            if (builder.length() > 0) builder.append(";");
            builder.append(pkg);
        }
        builder.append(";resolution:=");
        builder.append(resolution);
        if (!parameters.isEmpty())
        {
            for (Map.Entry<String,Object> entry : parameters.entrySet())
            {
                builder.append(";");
                builder.append(entry.getKey());
                builder.append("=");
                builder.append(entry.getValue());
            }
        }

        return builder.toString();
    }
}
