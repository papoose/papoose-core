// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import org.papoose.core.BundleGeneration;
import org.papoose.core.FragmentGeneration;

import java.util.Collections;
import java.util.List;
import java.util.Set;

/** */
class RequiredBundleWrapper implements CandidateBundle {
    private final CandidateBundle delegate;
    private final boolean reExport;

    RequiredBundleWrapper(CandidateBundle delegate, boolean reExport) {
        assert delegate != null;

        this.delegate = delegate;
        this.reExport = reExport;
    }

    public BundleGeneration getBundleGeneration() {
        return delegate.getBundleGeneration();
    }

    public List<FragmentGeneration> getFragments() {
        return delegate.getFragments();
    }

    public List<RequiredBundleWrapper> getCandidateRequiredBundles() {
        return Collections.emptyList();
    }

    public List<ImportDescriptionWrapper> getImports() {
        return delegate.getImports();
    }

    public Set<ExportDescriptionWrapper> getExports() {
        return delegate.getExports();
    }

    public boolean addCandidateWiring(CandidateWiring candidateWiring) {
        return delegate.addCandidateWiring(candidateWiring);
    }

    public boolean replaceCandidateWiring(CandidateWiring candidateWiring) {
        return delegate.replaceCandidateWiring(candidateWiring);
    }

    public Set<CandidateWiring> getWirings() {
        return delegate.getWirings();
    }

    public Set<CandidateWiring> getCandidateWirings() {
        return delegate.getCandidateWirings();
    }

    public boolean isReExport() {
        return reExport;
    }
}
