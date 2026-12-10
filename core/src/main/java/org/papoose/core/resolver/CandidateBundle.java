// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import java.util.List;
import java.util.Set;

import org.papoose.core.BundleGeneration;
import org.papoose.core.FragmentGeneration;

/**
 *
 */
public interface CandidateBundle
{
    BundleGeneration getBundleGeneration();

    List<FragmentGeneration> getFragments();

    List<RequiredBundleWrapper> getCandidateRequiredBundles();

    List<ImportDescriptionWrapper> getImports();

    Set<ExportDescriptionWrapper> getExports();

    boolean addCandidateWiring(CandidateWiring candidateWiring);

    boolean replaceCandidateWiring(CandidateWiring candidateWiring);

    Set<CandidateWiring> getWirings();

    Set<CandidateWiring> getCandidateWirings();
}
