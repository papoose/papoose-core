// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import org.osgi.framework.Bundle;
import org.osgi.framework.Constants;
import org.osgi.framework.Version;
import org.papoose.core.BundleGeneration;
import org.papoose.core.FragmentAttachmentDirective;
import org.papoose.core.FragmentGeneration;
import org.papoose.core.Generation;
import org.papoose.core.VersionRange;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.descriptions.FragmentDescription;
import org.papoose.core.descriptions.RequireDescription;
import org.papoose.core.resolver.BoundHost;
import org.papoose.core.resolver.Candidate;
import org.papoose.core.resolver.CandidateBundle;
import org.papoose.core.resolver.CheckPoint;
import org.papoose.core.resolver.ExportDescriptionWrapper;
import org.papoose.core.resolver.ImportDescriptionWrapper;
import org.papoose.core.resolver.Resolved;
import org.papoose.core.resolver.UnBound;
import org.papoose.core.resolver.UnResolved;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Static methods that the resolver uses to collect candidate bundles, fragments, and exports. */
public class ResolverUtils {
    private static final Comparator<Generation> BY_BUNDLE_ID =
            Comparator.comparingLong(Generation::getBundleId);

    /**
     * Returns a set of resolved and unresolved bundles. If a fragment is resolved to its host it is
     * not included in this set. Extensions are also not included in this set.
     *
     * @param bundles the original, full, set of bundles
     * @return the "cleaned" set of bundles
     */
    public static Set<Candidate> collectCanonicalSet(Set<Generation> bundles) {
        Set<Candidate> result = new HashSet<>();

        for (Generation generation : bundles) {
            if (generation instanceof BundleGeneration) {
                BundleGeneration bundleGeneration = (BundleGeneration) generation;

                if (generation.getState() != Bundle.INSTALLED) {
                    result.add(new Resolved(bundleGeneration));
                } else {
                    result.add(new UnBound(generation));
                }
            } else if (generation instanceof FragmentGeneration
                    && generation.getState() == Bundle.INSTALLED) {
                result.add(new UnBound(generation));
            }
        }

        return result;
    }

    /**
     * Returns the fragments in the canonical set that can attach to a host. A fragment can attach
     * if it is in the {@link Bundle#INSTALLED} state, its fragment description names the symbolic
     * name of the host, and the version range of its fragment description includes the version of
     * the host. If the {@code fragment-attachment} directive of the host is {@code never}, no
     * fragment can attach.
     *
     * @param host the host bundle generation
     * @param canonicalSet the canonical set of candidates
     * @return the fragments that can attach to the host, in ascending bundle id order
     */
    public static List<FragmentGeneration> collectAvailableFragments(
            BundleGeneration host, Set<Candidate> canonicalSet) {
        List<FragmentGeneration> result = new ArrayList<>();

        if (host.getArchiveStore().getFragmentAttachmentDirective()
                == FragmentAttachmentDirective.NEVER) {
            return result;
        }

        String hostSymbolName = host.getSymbolicName();
        Version hostVersion = host.getVersion();

        for (Candidate candidate : canonicalSet) {
            Generation generation;

            if (candidate instanceof UnResolved) {
                generation = ((UnResolved) candidate).getToBeResolved();

                if (generation instanceof FragmentGeneration) {
                    FragmentGeneration fragmentGeneration = (FragmentGeneration) generation;
                    FragmentDescription description =
                            fragmentGeneration.getArchiveStore().getFragmentDescription();

                    if (fragmentGeneration.getState() == Bundle.INSTALLED
                            && description.getSymbolName().equals(hostSymbolName)
                            && description.getVersionRange().includes(hostVersion)) {
                        result.add(fragmentGeneration);
                    }
                }
            }
        }

        Collections.sort(result, BY_BUNDLE_ID);

        return result;
    }

    /**
     * Returns the candidates that can host a fragment when the resolver resolves the fragment
     * alone. A fragment attaches to a host only when the resolver resolves that host.
     *
     * @param fragmentBundle the fragment generation
     * @return an empty list
     */
    public static List<Candidate> collectAvailableHosts(FragmentGeneration fragmentBundle) {
        return Collections.emptyList();
    }

    private static int compareRequired(Candidate first, Candidate second) {
        boolean firstResolved = first instanceof Resolved;
        boolean secondResolved = second instanceof Resolved;
        if (firstResolved != secondResolved) {
            return firstResolved ? -1 : 1;
        }

        Generation firstGeneration = first.getGeneration();
        Generation secondGeneration = second.getGeneration();
        int byVersion = secondGeneration.getVersion().compareTo(firstGeneration.getVersion());
        if (byVersion != 0) {
            return byVersion;
        }

        return Long.compare(firstGeneration.getBundleId(), secondGeneration.getBundleId());
    }

    /**
     * Returns the used candidate bundles of the check point that match a require description.
     *
     * <p>A bundle matches if its symbolic name equals the symbolic name of the require description.
     * If the require description has a {@code bundle-version} attribute, the version range of that
     * attribute must also include the version of the bundle.
     *
     * <p>The result has the resolved bundles first. In each group, a higher bundle version comes
     * before a lower bundle version, and for the same version a lower bundle id comes first.
     *
     * @param requireDescription the require description to match
     * @param checkPoint the check point of the resolver
     * @return the used candidate bundles that match the require description, in the order above
     */
    public static List<CandidateBundle> collectEligibleBundlesFromUsed(
            RequireDescription requireDescription, CheckPoint checkPoint) {
        List<CandidateBundle> result = new ArrayList<>();
        Map<String, Object> prameters = requireDescription.getParameters();

        for (CandidateBundle candidate : checkPoint.getUsed()) {
            if (candidate instanceof Resolved) {
                Resolved resolvedHost = (Resolved) candidate;
                BundleGeneration bundleGeneration = resolvedHost.getBundleGeneration();

                if (requireDescription.getSymbolName().equals(bundleGeneration.getSymbolicName())) {
                    if (prameters.containsKey(Constants.BUNDLE_VERSION_ATTRIBUTE)) {
                        VersionRange range =
                                (VersionRange) prameters.get(Constants.BUNDLE_VERSION_ATTRIBUTE);

                        if (range.includes(bundleGeneration.getVersion())) {
                            result.add(candidate);
                        }
                    } else {
                        result.add(candidate);
                    }
                }
            } else if (candidate instanceof UnBound) {
                assert false;
            } else {
                BoundHost bound = (BoundHost) candidate;
                BundleGeneration bundleGeneration = bound.getBundleGeneration();

                if (requireDescription.getSymbolName().equals(bundleGeneration.getSymbolicName())) {
                    if (prameters.containsKey(Constants.BUNDLE_VERSION_ATTRIBUTE)) {
                        VersionRange range =
                                (VersionRange) prameters.get(Constants.BUNDLE_VERSION_ATTRIBUTE);

                        if (range.includes(bundleGeneration.getVersion())) {
                            result.add(candidate);
                        }
                    } else {
                        result.add(candidate);
                    }
                }
            }
        }

        result.sort((first, second) -> compareRequired((Candidate) first, (Candidate) second));

        return result;
    }

    /**
     * Returns the unused candidates of the check point that match a require description.
     *
     * <p>A bundle matches if its symbolic name equals the symbolic name of the require description.
     * If the require description has a {@code bundle-version} attribute, the version range of that
     * attribute must also include the version of the bundle.
     *
     * <p>The result has the resolved bundles first. In each group, a higher bundle version comes
     * before a lower bundle version, and for the same version a lower bundle id comes first.
     *
     * @param requireDescription the require description to match
     * @param checkPoint the check point of the resolver
     * @return the unused candidates that match the require description, in the order above
     */
    public static List<Candidate> collectEligibleBundlesFromUnused(
            RequireDescription requireDescription, CheckPoint checkPoint) {
        List<Candidate> result = new ArrayList<>();
        Map<String, Object> prameters = requireDescription.getParameters();

        for (Candidate candidate : checkPoint.getUnused()) {
            if (candidate instanceof Resolved) {
                Resolved resolvedHost = (Resolved) candidate;
                BundleGeneration bundleGeneration = resolvedHost.getBundleGeneration();

                if (requireDescription.getSymbolName().equals(bundleGeneration.getSymbolicName())) {
                    if (prameters.containsKey(Constants.BUNDLE_VERSION_ATTRIBUTE)) {
                        VersionRange range =
                                (VersionRange) prameters.get(Constants.BUNDLE_VERSION_ATTRIBUTE);

                        if (range.includes(bundleGeneration.getVersion())) {
                            result.add(candidate);
                        }
                    } else {
                        result.add(candidate);
                    }
                }
            } else if (candidate instanceof UnBound) {
                UnBound unBound = (UnBound) candidate;
                Generation bundleGeneration = unBound.getToBeResolved();

                if (requireDescription.getSymbolName().equals(bundleGeneration.getSymbolicName())) {
                    if (prameters.containsKey(Constants.BUNDLE_VERSION_ATTRIBUTE)) {
                        VersionRange range =
                                (VersionRange) prameters.get(Constants.BUNDLE_VERSION_ATTRIBUTE);

                        if (range.includes(bundleGeneration.getVersion())) {
                            result.add(candidate);
                        }
                    } else {
                        result.add(candidate);
                    }
                }
            } else {
                assert false;
            }
        }

        result.sort(ResolverUtils::compareRequired);

        return result;
    }

    /**
     * Returns the exports of the used candidate bundles that export the package of an import. This
     * method ignores the bundle that the check point is resolving.
     *
     * @param targetImport the import to match
     * @param checkPoint the check point of the resolver
     * @return the exports that contain the package of the import, in the order of the exporter
     *     preferences of the OSGi core specification, section 3.7
     */
    public static List<ExportDescriptionWrapper> collectEligibleExportsFromUsed(
            ImportDescriptionWrapper targetImport, CheckPoint checkPoint) {
        BoundHost resolving = checkPoint.getResolving();
        String importPackage = targetImport.getPackageName();
        List<ExportDescriptionWrapper> results = new ArrayList<>();

        for (CandidateBundle candidateBundle : checkPoint.getUsed()) {
            if (!candidateBundle.equals(resolving)) {
                for (ExportDescriptionWrapper exportDescriptionWrapper :
                        candidateBundle.getExports()) {
                    for (String exportPackage :
                            exportDescriptionWrapper.getExportDescription().getPackageNames()) {
                        if (importPackage.equals(exportPackage)) {
                            results.add(exportDescriptionWrapper);
                            break;
                        }
                    }
                }
            }
        }

        results.sort(ResolverUtils::compareExportPreference);

        return results;
    }

    /**
     * Returns the exports of the unused candidates that export the package of an import. Each
     * returned wrapper holds the export description and the candidate that declares it.
     *
     * @param targetImport the import to match
     * @param checkPoint the check point of the resolver
     * @return the exports that contain the package of the import, in the order of the exporter
     *     preferences of the OSGi core specification, section 3.7
     */
    public static List<ExportDescriptionWrapper> collectEligibleExportsFromUnused(
            ImportDescriptionWrapper targetImport, CheckPoint checkPoint) {
        String importPackage = targetImport.getPackageName();
        List<ExportDescriptionWrapper> results = new ArrayList<>();

        for (Candidate candidate : checkPoint.getUnused()) {
            if (candidate instanceof Resolved) {
                Resolved resolved = (Resolved) candidate;
                Generation generation = resolved.getBundleGeneration();

                for (ExportDescription exportDescription :
                        generation.getArchiveStore().getExportDescriptions()) {
                    for (String exportPackage : exportDescription.getPackageNames()) {
                        if (importPackage.equals(exportPackage)) {
                            results.add(new ExportDescriptionWrapper(exportDescription, candidate));
                            break;
                        }
                    }
                }
            } else {
                UnBound unBound = (UnBound) candidate;
                Generation generation = unBound.getToBeResolved();

                for (ExportDescription exportDescription :
                        generation.getArchiveStore().getExportDescriptions()) {
                    for (String exportPackage : exportDescription.getPackageNames()) {
                        if (importPackage.equals(exportPackage)) {
                            results.add(new ExportDescriptionWrapper(exportDescription, candidate));
                            break;
                        }
                    }
                }
            }
        }

        results.sort(ResolverUtils::compareExportPreference);

        return results;
    }

    /**
     * Returns the exports of the unresolved bundles of the check point that export the package of
     * an import. Each returned wrapper holds the export description and the unresolved bundle that
     * declares it.
     *
     * @param targetImport the import to match
     * @param checkPoint the check point of the resolver
     * @return the exports that contain the package of the import, in the order of the exporter
     *     preferences of the OSGi core specification, section 3.7
     */
    public static List<ExportDescriptionWrapper> collectEligibleExportsFromUnresolved(
            ImportDescriptionWrapper targetImport, CheckPoint checkPoint) {
        String importPackage = targetImport.getPackageName();
        List<ExportDescriptionWrapper> results = new ArrayList<>();

        for (UnBound unBound : checkPoint.getUnResolved()) {
            Generation generation = unBound.getToBeResolved();

            for (ExportDescription exportDescription :
                    generation.getArchiveStore().getExportDescriptions()) {
                for (String exportPackage : exportDescription.getPackageNames()) {
                    if (importPackage.equals(exportPackage)) {
                        results.add(new ExportDescriptionWrapper(exportDescription, unBound));
                        break;
                    }
                }
            }
        }

        results.sort(ResolverUtils::compareExportPreference);

        return results;
    }

    /**
     * Compares two exports by the exporter preferences of the OSGi core specification, section 3.7.
     * An export of a resolved exporter comes first. Then an export with a higher version comes
     * first. Then an export of an exporter with a lower bundle id comes first.
     *
     * @param first the first export
     * @param second the second export
     * @return a negative number if the first export comes first, a positive number if the second
     *     export comes first, or zero if the two exports have the same position
     */
    private static int compareExportPreference(
            ExportDescriptionWrapper first, ExportDescriptionWrapper second) {
        int result = Boolean.compare(isUnresolvedExporter(first), isUnresolvedExporter(second));
        if (result != 0) {
            return result;
        }

        Version firstVersion = exportVersion(first);
        Version secondVersion = exportVersion(second);
        result = secondVersion.compareTo(firstVersion);
        if (result != 0) {
            return result;
        }

        return Long.compare(exporterBundleId(first), exporterBundleId(second));
    }

    private static boolean isUnresolvedExporter(ExportDescriptionWrapper wrapper) {
        return !(wrapper.getCandidate() instanceof Resolved);
    }

    private static long exporterBundleId(ExportDescriptionWrapper wrapper) {
        return wrapper.getCandidate().getGeneration().getBundleId();
    }

    private static Version exportVersion(ExportDescriptionWrapper wrapper) {
        return (Version)
                wrapper.getExportDescription().getParameters().get(Constants.VERSION_ATTRIBUTE);
    }

    private ResolverUtils() {}
}
