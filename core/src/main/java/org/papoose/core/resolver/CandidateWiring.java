// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.util.ToStringCreator;

/** */
class CandidateWiring {
    private final String packageName;
    private final ExportDescription exportDescription;
    private final Candidate candidate;

    public CandidateWiring(
            String packageName, ExportDescription exportDescription, Candidate candidate) {
        assert packageName != null;
        assert exportDescription != null;
        assert candidate != null;

        this.packageName = packageName;
        this.exportDescription = exportDescription;
        this.candidate = candidate;
    }

    public CandidateWiring(CandidateWiring that, Candidate candidate) {
        assert candidate != null;

        this.packageName = that.packageName;
        this.exportDescription = that.exportDescription;
        this.candidate = candidate;
    }

    public String getPackageName() {
        return packageName;
    }

    public ExportDescription getExportDescription() {
        return exportDescription;
    }

    public Candidate getCandidate() {
        return candidate;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        CandidateWiring candidateWiring = (CandidateWiring) o;

        return packageName.equals(candidateWiring.packageName);
    }

    @Override
    public int hashCode() {
        return packageName.hashCode();
    }

    @Override
    public String toString() {
        ToStringCreator creator = new ToStringCreator(this);

        creator.append("packageName", packageName);
        creator.append("exportDescription", exportDescription);
        creator.append("candidate", candidate);

        return creator.toString();
    }
}
