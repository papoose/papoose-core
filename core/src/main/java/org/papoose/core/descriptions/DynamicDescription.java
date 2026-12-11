// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import org.osgi.framework.Version;
import org.papoose.core.VersionRange;

import java.util.Collections;
import java.util.Map;
import java.util.Set;

/** One entry of the {@code DynamicImport-Package} header of a bundle. */
public class DynamicDescription {
    /**
     * The default version range. This range starts at version 0.0.0, includes version 0.0.0, and
     * has no end version.
     */
    public static final VersionRange DEFAULT_VERSION_RANGE =
            new VersionRange(new Version(0, 0, 0), null, true, false);

    private final Set<String> packagePatterns;
    private final Map<String, Object> parameters;

    /**
     * Creates a description of one dynamic import entry. The description keeps unmodifiable views
     * of the set and the map.
     *
     * @param packagePatterns the package name patterns of the entry
     * @param parameters the parameters of the entry
     */
    public DynamicDescription(Set<String> packagePatterns, Map<String, Object> parameters) {
        this.packagePatterns = Collections.unmodifiableSet(packagePatterns);
        this.parameters = Collections.unmodifiableMap(parameters);
    }

    /**
     * Returns the package name patterns of this entry.
     *
     * @return an unmodifiable set of package name patterns
     */
    public Set<String> getPackagePatterns() {
        return packagePatterns;
    }

    /**
     * Returns the parameters of this entry.
     *
     * @return an unmodifiable map of parameter names to values
     */
    public Map<String, Object> getParameters() {
        return parameters;
    }
}
