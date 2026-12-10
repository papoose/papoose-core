// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import java.util.List;
import java.util.Set;

import org.papoose.core.BundleGeneration;
import org.papoose.core.FragmentGeneration;

/**
 * A candidate that holds the imports, exports, required bundles, and
 * wirings of a bundle generation.
 */
public interface CandidateBundle
{
    /**
     * Returns the bundle generation of this candidate bundle.
     *
     * @return the bundle generation of this candidate bundle
     */
    BundleGeneration getBundleGeneration();

    /**
     * Returns the fragment generations of this candidate bundle.
     *
     * @return the fragment generations of this candidate bundle
     */
    List<FragmentGeneration> getFragments();

    /**
     * Returns the required bundles that the resolver added to this candidate
     * bundle.
     *
     * @return the candidate required bundles
     */
    List<RequiredBundleWrapper> getCandidateRequiredBundles();

    /**
     * Returns the imports of this candidate bundle, with one wrapper for
     * each imported package name.
     *
     * @return the imports of this candidate bundle
     */
    List<ImportDescriptionWrapper> getImports();

    /**
     * Returns the exports of this candidate bundle.
     *
     * @return the exports of this candidate bundle
     */
    Set<ExportDescriptionWrapper> getExports();

    /**
     * Adds a candidate wiring to this candidate bundle.
     *
     * @param candidateWiring the candidate wiring to add
     * @return {@code true} if the candidate wirings did not already contain
     *         an equal wiring, {@code false} otherwise
     */
    boolean addCandidateWiring(CandidateWiring candidateWiring);

    /**
     * Replaces the candidate wiring that is equal to the given candidate
     * wiring.
     *
     * @param candidateWiring the candidate wiring to put in place of the
     *                        equal candidate wiring
     * @return {@code true} if the replacement occurred, {@code false} otherwise
     */
    boolean replaceCandidateWiring(CandidateWiring candidateWiring);

    /**
     * Returns all wirings of this candidate bundle.
     *
     * @return all wirings of this candidate bundle
     */
    Set<CandidateWiring> getWirings();

    /**
     * Returns the candidate wirings of this candidate bundle.
     *
     * @return the candidate wirings of this candidate bundle
     */
    Set<CandidateWiring> getCandidateWirings();
}
