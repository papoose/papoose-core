// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import org.papoose.core.BundleGeneration;

/**
 * A required bundle of a candidate bundle. The candidate identifies the bundle generation of the
 * required bundle. The required bundle can be resolved, bound or unbound in the current resolve.
 */
class RequiredBundleWrapper {
    private final Candidate candidate;
    private final boolean reExport;

    /**
     * Creates a required bundle.
     *
     * @param candidate the candidate of the required bundle. Its generation must be a {@link
     *     BundleGeneration}.
     * @param reExport {@code true} if the requiring bundle re-exports the packages of the required
     *     bundle
     */
    RequiredBundleWrapper(Candidate candidate, boolean reExport) {
        assert candidate != null;
        assert candidate.getGeneration() instanceof BundleGeneration;

        this.candidate = candidate;
        this.reExport = reExport;
    }

    /**
     * Returns the bundle generation of the required bundle.
     *
     * @return the bundle generation of the required bundle
     */
    public BundleGeneration getBundleGeneration() {
        return (BundleGeneration) candidate.getGeneration();
    }

    /**
     * Returns whether the requiring bundle re-exports the packages of the required bundle.
     *
     * @return {@code true} if the visibility of the require description is {@code reexport}
     */
    public boolean isReExport() {
        return reExport;
    }
}
