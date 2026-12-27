// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import org.papoose.core.BundleGeneration;
import org.papoose.core.FragmentGeneration;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.descriptions.ImportDescription;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.util.ResolverUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A candidate bundle for a resolved bundle generation. */
public class Resolved extends Candidate implements CandidateBundle {
    private final List<RequiredBundleWrapper> candidateRequiredBundles = new ArrayList<>();
    private final List<ImportDescriptionWrapper> imports = new ArrayList<>();
    private final Set<ExportDescriptionWrapper> exports = new HashSet<>();
    private final Set<CandidateWiring> wirings = new HashSet<>();
    private final Set<CandidateWiring> candidateWirings = new HashSet<>();

    /**
     * Creates a candidate bundle for a resolved bundle generation. The constructor creates one
     * import wrapper for each package name of each import description in the archive store. It
     * creates one export wrapper for each export description in the archive store, and for each
     * export description that the attached fragments add, see {@link
     * ResolverUtils#collectFragmentExports(BundleGeneration, List)}.
     *
     * @param bundleGeneration the resolved bundle generation
     */
    public Resolved(BundleGeneration bundleGeneration) {
        super(bundleGeneration);

        final ArchiveStore archiveStore = bundleGeneration.getArchiveStore();
        for (ImportDescription description : archiveStore.getImportDescriptions()) {
            for (String packageName : description.getPackageNames()) {
                imports.add(new ImportDescriptionWrapper(packageName, description));
            }
        }
        for (ExportDescription description : archiveStore.getExportDescriptions()) {
            exports.add(new ExportDescriptionWrapper(description, this));
        }
        List<ExportDescription> fragmentExports =
                ResolverUtils.collectFragmentExports(
                        bundleGeneration, bundleGeneration.getFragments());
        for (ExportDescription description : fragmentExports) {
            exports.add(new ExportDescriptionWrapper(description, this));
        }
    }

    public BundleGeneration getBundleGeneration() {
        return (BundleGeneration) getGeneration();
    }

    public List<FragmentGeneration> getFragments() {
        return Collections.unmodifiableList(getBundleGeneration().getFragments());
    }

    public List<RequiredBundleWrapper> getCandidateRequiredBundles() {
        return Collections.unmodifiableList(candidateRequiredBundles);
    }

    public List<ImportDescriptionWrapper> getImports() {
        return Collections.unmodifiableList(imports);
    }

    public Set<ExportDescriptionWrapper> getExports() {
        return Collections.unmodifiableSet(exports);
    }

    @Override
    public boolean addCandidateWiring(CandidateWiring candidateWiring) {
        return candidateWirings.add(candidateWiring);
    }

    @Override
    public boolean replaceCandidateWiring(CandidateWiring candidateWiring) {
        return candidateWirings.remove(candidateWiring) && candidateWirings.add(candidateWiring);
    }

    @Override
    public Set<CandidateWiring> getWirings() {
        Set<CandidateWiring> result = new HashSet<>();

        result.addAll(wirings);
        result.addAll(candidateWirings);

        return Collections.unmodifiableSet(result);
    }

    public Set<CandidateWiring> getCandidateWirings() {
        return Collections.unmodifiableSet(candidateWirings);
    }

    /**
     * Adds a candidate required bundle to this resolved candidate bundle.
     *
     * @param requiredBundleWrapper the candidate required bundle to add
     */
    public void addCandidateRequiredBundle(RequiredBundleWrapper requiredBundleWrapper) {
        // TODO: Implement this method.
    }
}
