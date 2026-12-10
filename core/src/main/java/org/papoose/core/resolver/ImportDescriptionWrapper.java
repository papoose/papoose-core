// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import java.util.Map;

import org.papoose.core.descriptions.ImportDescription;
import org.papoose.core.descriptions.Resolution;

/**
 *
 */
public class ImportDescriptionWrapper
{
    private final String packageName;
    private final ImportDescription importDescription;

    public ImportDescriptionWrapper(String packageName, ImportDescription importDescription)
    {
        assert packageName != null;
        assert importDescription != null;

        this.packageName = packageName;
        this.importDescription = importDescription;
    }

    public String getPackageName()
    {
        return packageName;
    }

    public Map<String, Object> getParameters()
    {
        return importDescription.getParameters();
    }

    public ImportDescription getImportDescription()
    {
        return importDescription;
    }

    public String toString()
    {
        return packageName;
    }

    public boolean isMandatory()
    {
        return importDescription.getResolution() == Resolution.MANDATORY;
    }

    @Override
    public boolean equals(Object o)
    {
        if (this == o) return true;
        if (!(o instanceof ImportDescriptionWrapper)) return false;

        ImportDescriptionWrapper that = (ImportDescriptionWrapper) o;

        return packageName.equals(that.packageName);
    }

    @Override
    public int hashCode()
    {
        return packageName.hashCode();
    }
}
