// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import org.osgi.framework.Version;
import org.papoose.core.descriptions.ExportDescription;

/**
 * A simple wrapper to make sure that export descriptions are searched in the proper order. This
 * wrapper assumes that <code>BundleImpl</code> classes initially sort by their resolution status,
 * i.e. resolved bundles appear before un-resolved bundles.
 *
 * <p>TODO: So why don't we include status in compareTo()?
 */
public class ExportDescriptionWrapper implements Comparable<ExportDescriptionWrapper> {
    private final ExportDescription exportDescription;
    private final Candidate candidate;
    private final Version version;

    /**
     * Creates a wrapper for an export description of a candidate. The constructor reads the version
     * from the "version" parameter of the export description.
     *
     * @param exportDescription the export description to wrap
     * @param candidate the candidate that supplies the export description
     */
    public ExportDescriptionWrapper(ExportDescription exportDescription, Candidate candidate) {
        this.exportDescription = exportDescription;
        this.candidate = candidate;
        this.version = (Version) exportDescription.getParameters().get("version");

        assert version != null;
    }

    /**
     * Returns the wrapped export description.
     *
     * @return the wrapped export description
     */
    public ExportDescription getExportDescription() {
        return exportDescription;
    }

    /**
     * Returns the candidate that supplies the export description.
     *
     * @return the candidate that supplies the export description
     */
    public Candidate getCandidate() {
        return candidate;
    }

    @Override
    public int compareTo(ExportDescriptionWrapper o) {
        int result = version.compareTo(o.version);
        if (result == 0) {
            result =
                    (int)
                            (candidate.getGeneration().getBundleId()
                                    - o.getCandidate().getGeneration().getBundleId());
        }
        if (result == 0) {
            result =
                    candidate.getGeneration().getState()
                            - o.getCandidate().getGeneration().getState();
        }
        return result;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ExportDescriptionWrapper)) {
            return false;
        }

        ExportDescriptionWrapper that = (ExportDescriptionWrapper) o;

        return exportDescription.equals(that.exportDescription);
    }

    @Override
    public int hashCode() {
        return exportDescription.hashCode();
    }

    @Override
    public String toString() {
        return exportDescription.toString();
    }
}
