// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundlePermission;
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

import java.security.Permission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Static methods that the resolver uses to collect candidate bundles, fragments, and exports. */
public class ResolverUtils {
    private static final Comparator<Generation> BY_BUNDLE_ID =
            Comparator.comparingLong(Generation::getBundleId);

    /**
     * Returns a set of resolved and unresolved bundles. A fragment is in the set only if it is the
     * current generation of its bundle and its state is {@link Bundle#INSTALLED} or {@link
     * Bundle#RESOLVED}. A resolved fragment can attach to one more host. Extensions are not in the
     * set.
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
                    && isAttachable((FragmentGeneration) generation)) {
                result.add(new UnBound(generation));
            }
        }

        return result;
    }

    private static boolean isAttachable(FragmentGeneration fragment) {
        int state = fragment.getState();
        if (state != Bundle.INSTALLED && state != Bundle.RESOLVED) {
            return false;
        }

        return fragment.isCurrent();
    }

    /**
     * Returns the fragments in the canonical set that can attach to a host. A fragment can attach
     * if it is the current generation of its bundle, it is in the {@link Bundle#INSTALLED} or the
     * {@link Bundle#RESOLVED} state, its fragment description names the symbolic name of the host,
     * and the version range of its fragment description includes the version of the host. The
     * fragment must have {@code BundlePermission[<host symbolic name>, FRAGMENT]}. For each
     * fragment symbolic name, only the fragment with the highest version can attach.
     *
     * <p>No fragment can attach if the {@code fragment-attachment} directive of the host is {@code
     * never}, if the host has no symbolic name, or if the host does not have {@code
     * BundlePermission[<host symbolic name>, HOST]}. The permission checks include the local
     * permissions of each archive, see {@link Generation#isPermitted(Permission)}.
     *
     * @param host the host bundle generation
     * @param canonicalSet the canonical set of candidates
     * @return the fragments that can attach to the host, in ascending bundle id order
     */
    public static List<FragmentGeneration> collectAvailableFragments(
            BundleGeneration host, Set<Candidate> canonicalSet) {
        List<FragmentGeneration> result = new ArrayList<>();

        String hostSymbolName = host.getSymbolicName();
        if (hostSymbolName == null
                || host.getArchiveStore().getFragmentAttachmentDirective()
                        == FragmentAttachmentDirective.NEVER) {
            return result;
        }

        Version hostVersion = host.getVersion();
        Permission fragmentPermission =
                new BundlePermission(hostSymbolName, BundlePermission.FRAGMENT);
        Map<String, FragmentGeneration> highest = new HashMap<>();

        for (Candidate candidate : canonicalSet) {
            if (!(candidate instanceof UnResolved)) {
                continue;
            }

            Generation generation = ((UnResolved) candidate).getToBeResolved();
            if (!(generation instanceof FragmentGeneration)) {
                continue;
            }

            FragmentGeneration fragmentGeneration = (FragmentGeneration) generation;
            FragmentDescription description =
                    fragmentGeneration.getArchiveStore().getFragmentDescription();

            if (isAttachable(fragmentGeneration)
                    && description.getSymbolName().equals(hostSymbolName)
                    && description.getVersionRange().includes(hostVersion)
                    && fragmentGeneration.isPermitted(fragmentPermission)) {
                String name = fragmentGeneration.getSymbolicName();
                FragmentGeneration other = highest.get(name);

                if (other == null
                        || fragmentGeneration.getVersion().compareTo(other.getVersion()) > 0) {
                    highest.put(name, fragmentGeneration);
                }
            }
        }

        if (highest.isEmpty()) {
            return result;
        }

        Permission hostPermission = new BundlePermission(hostSymbolName, BundlePermission.HOST);
        if (!host.isPermitted(hostPermission)) {
            return result;
        }

        result.addAll(highest.values());
        Collections.sort(result, BY_BUNDLE_ID);

        return result;
    }

    /**
     * Returns the export descriptions of fragments that a host adds to its own exports. The result
     * has the export descriptions of each fragment, in list order. It does not have an export
     * description whose exact definition is already in the exports of the host or of an earlier
     * fragment. Two definitions are equal if they have the same package names, the same {@code
     * uses}, {@code mandatory}, {@code include} and {@code exclude} directives, and the same
     * parameters other than {@code bundle-symbolic-name} and {@code bundle-version}.
     *
     * @param host the host bundle generation
     * @param fragments the fragment generations of the host
     * @return a new list of the export descriptions that the fragments add
     */
    public static List<ExportDescription> collectFragmentExports(
            BundleGeneration host, List<FragmentGeneration> fragments) {
        List<ExportDescription> present =
                new ArrayList<>(host.getArchiveStore().getExportDescriptions());
        List<ExportDescription> result = new ArrayList<>();

        for (FragmentGeneration fragment : fragments) {
            for (ExportDescription description :
                    fragment.getArchiveStore().getExportDescriptions()) {
                if (!containsDefinition(present, description)) {
                    present.add(description);
                    result.add(description);
                }
            }
        }

        return result;
    }

    private static boolean containsDefinition(
            List<ExportDescription> descriptions, ExportDescription target) {
        for (ExportDescription description : descriptions) {
            if (isSameDefinition(description, target)) {
                return true;
            }
        }

        return false;
    }

    private static boolean isSameDefinition(ExportDescription first, ExportDescription second) {
        return first.getPackageNames().equals(second.getPackageNames())
                && first.getUses().equals(second.getUses())
                && first.getMandatory().equals(second.getMandatory())
                && isSamePatterns(first.getInclude(), second.getInclude())
                && isSamePatterns(first.getExclude(), second.getExclude())
                && definingParameters(first).equals(definingParameters(second));
    }

    private static boolean isSamePatterns(List<String[]> first, List<String[]> second) {
        if (first.size() != second.size()) {
            return false;
        }

        for (int i = 0; i < first.size(); i++) {
            if (!Arrays.equals(first.get(i), second.get(i))) {
                return false;
            }
        }

        return true;
    }

    private static Map<String, Object> definingParameters(ExportDescription description) {
        Map<String, Object> result = new HashMap<>(description.getParameters());
        result.remove(Constants.BUNDLE_SYMBOLICNAME_ATTRIBUTE);
        result.remove(Constants.BUNDLE_VERSION_ATTRIBUTE);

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
     * Returns whether the current bound host of a check point can require a symbolic name. Each
     * generation of the bound host that declares a {@code Require-Bundle} entry for the name must
     * have {@code BundlePermission[<symbolic name>, REQUIRE]}. The host is a declaring generation
     * only if its own header has an entry for the name. The permission checks include the local
     * permissions of each archive, see {@link Generation#isPermitted(Permission)}.
     *
     * @param requireDescription the require description of the entry
     * @param checkPoint the check point of the resolver
     * @return {@code true} if each declaring generation has the permission
     */
    public static boolean isRequirePermitted(
            RequireDescription requireDescription, CheckPoint checkPoint) {
        String symbolicName = requireDescription.getSymbolName();
        Permission permission = new BundlePermission(symbolicName, BundlePermission.REQUIRE);

        for (Generation generation : collectDeclaringGenerations(symbolicName, checkPoint)) {
            if (!generation.isPermitted(permission)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns the generations of the current bound host of a check point that declare a {@code
     * Require-Bundle} entry for a symbolic name. These are the host, if its archive has such an
     * entry, and each bound fragment whose archive has such an entry.
     *
     * @param symbolicName the symbolic name of the entry
     * @param checkPoint the check point of the resolver
     * @return a new list of the declaring generations, the host first
     */
    private static List<Generation> collectDeclaringGenerations(
            String symbolicName, CheckPoint checkPoint) {
        BoundHost resolving = checkPoint.getResolving();
        List<Generation> result = new ArrayList<>();

        BundleGeneration host = resolving.getBundleGeneration();
        if (declaresRequire(host, symbolicName)) {
            result.add(host);
        }
        for (FragmentGeneration fragment : resolving.getFragments()) {
            if (declaresRequire(fragment, symbolicName)) {
                result.add(fragment);
            }
        }

        return result;
    }

    private static boolean declaresRequire(Generation generation, String symbolicName) {
        for (RequireDescription description :
                generation.getArchiveStore().getRequireDescriptions()) {
            if (symbolicName.equals(description.getSymbolName())) {
                return true;
            }
        }

        return false;
    }

    /**
     * Returns whether a bundle generation is eligible for a require description. Its symbolic name
     * must equal the symbolic name of the require description. If the require description has a
     * {@code bundle-version} attribute, the version range of that attribute must include the
     * version of the bundle. The bundle generation must have {@code BundlePermission[<symbolic
     * name>, PROVIDE]} for the symbolic name of each declaring generation.
     *
     * @param requireDescription the require description to match
     * @param bundleGeneration the bundle generation to examine
     * @param declaring the generations that declare the require description
     * @return {@code true} if the bundle generation is eligible
     */
    private static boolean isEligible(
            RequireDescription requireDescription,
            Generation bundleGeneration,
            List<Generation> declaring) {
        if (!requireDescription.getSymbolName().equals(bundleGeneration.getSymbolicName())) {
            return false;
        }

        Map<String, Object> parameters = requireDescription.getParameters();
        if (parameters.containsKey(Constants.BUNDLE_VERSION_ATTRIBUTE)) {
            VersionRange range = (VersionRange) parameters.get(Constants.BUNDLE_VERSION_ATTRIBUTE);
            if (!range.includes(bundleGeneration.getVersion())) {
                return false;
            }
        }

        for (Generation requirer : declaring) {
            String requirerName = requirer.getSymbolicName();
            Permission permission = new BundlePermission(requirerName, BundlePermission.PROVIDE);
            if (!bundleGeneration.isPermitted(permission)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns the used candidate bundles of the check point that are eligible for a require
     * description of the current bound host.
     *
     * <p>A bundle is eligible if its symbolic name equals the symbolic name of the require
     * description. If the require description has a {@code bundle-version} attribute, the version
     * range of that attribute must also include the version of the bundle. The bundle must have
     * {@code BundlePermission[<symbolic name>, PROVIDE]} for the symbolic name of each generation
     * of the current bound host that declares the require description, see {@link
     * #isRequirePermitted(RequireDescription, CheckPoint)}.
     *
     * <p>The result has the resolved bundles first. In each group, a higher bundle version comes
     * before a lower bundle version, and for the same version a lower bundle id comes first.
     *
     * @param requireDescription the require description to match
     * @param checkPoint the check point of the resolver
     * @return the used candidate bundles that are eligible, in the order above
     */
    public static List<CandidateBundle> collectEligibleBundlesFromUsed(
            RequireDescription requireDescription, CheckPoint checkPoint) {
        String symbolicName = requireDescription.getSymbolName();
        List<Generation> declaring = collectDeclaringGenerations(symbolicName, checkPoint);
        List<CandidateBundle> result = new ArrayList<>();

        for (CandidateBundle candidate : checkPoint.getUsed()) {
            BundleGeneration bundleGeneration = candidate.getBundleGeneration();
            if (isEligible(requireDescription, bundleGeneration, declaring)) {
                result.add(candidate);
            }
        }

        result.sort((first, second) -> compareRequired((Candidate) first, (Candidate) second));

        return result;
    }

    /**
     * Returns the unused candidates of the check point that are eligible for a require description
     * of the current bound host. A candidate is eligible as {@link
     * #collectEligibleBundlesFromUsed(RequireDescription, CheckPoint)} says. A fragment is not
     * eligible.
     *
     * <p>The result has the resolved bundles first. In each group, a higher bundle version comes
     * before a lower bundle version, and for the same version a lower bundle id comes first.
     *
     * @param requireDescription the require description to match
     * @param checkPoint the check point of the resolver
     * @return the unused candidates that are eligible, in the order above
     */
    public static List<Candidate> collectEligibleBundlesFromUnused(
            RequireDescription requireDescription, CheckPoint checkPoint) {
        return collectEligibleBundles(requireDescription, checkPoint, checkPoint.getUnused());
    }

    /**
     * Returns the unresolved candidates of the check point that are eligible for a require
     * description of the current bound host. A candidate is eligible as {@link
     * #collectEligibleBundlesFromUsed(RequireDescription, CheckPoint)} says. A fragment is not
     * eligible.
     *
     * <p>In the result, a higher bundle version comes before a lower bundle version, and for the
     * same version a lower bundle id comes first.
     *
     * @param requireDescription the require description to match
     * @param checkPoint the check point of the resolver
     * @return the unresolved candidates that are eligible, in the order above
     */
    public static List<UnBound> collectEligibleBundlesFromUnresolved(
            RequireDescription requireDescription, CheckPoint checkPoint) {
        return collectEligibleBundles(requireDescription, checkPoint, checkPoint.getUnResolved());
    }

    private static <T extends Candidate> List<T> collectEligibleBundles(
            RequireDescription requireDescription,
            CheckPoint checkPoint,
            Collection<T> candidates) {
        String symbolicName = requireDescription.getSymbolName();
        List<Generation> declaring = collectDeclaringGenerations(symbolicName, checkPoint);
        List<T> result = new ArrayList<>();

        for (T candidate : candidates) {
            Generation generation = candidate.getGeneration();
            if (generation instanceof BundleGeneration
                    && isEligible(requireDescription, generation, declaring)) {
                result.add(candidate);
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
     * returned wrapper holds the export description and the candidate that declares it. A resolved
     * candidate also offers the exports of its attached fragments, and an unbound host also offers
     * the exports of the fragments that can attach to it, see {@link
     * #collectFragmentExports(BundleGeneration, List)}.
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
                BundleGeneration generation = resolved.getBundleGeneration();
                List<ExportDescription> exportDescriptions =
                        new ArrayList<>(generation.getArchiveStore().getExportDescriptions());
                exportDescriptions.addAll(
                        collectFragmentExports(generation, generation.getFragments()));

                for (ExportDescription exportDescription : exportDescriptions) {
                    for (String exportPackage : exportDescription.getPackageNames()) {
                        if (importPackage.equals(exportPackage)) {
                            results.add(new ExportDescriptionWrapper(exportDescription, candidate));
                            break;
                        }
                    }
                }
            } else {
                UnBound unBound = (UnBound) candidate;
                List<ExportDescription> exportDescriptions =
                        collectUnboundExports(unBound, checkPoint);

                for (ExportDescription exportDescription : exportDescriptions) {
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
     * declares it. An unresolved host also offers the exports of the fragments that can attach to
     * it, see {@link #collectFragmentExports(BundleGeneration, List)}.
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
            List<ExportDescription> exportDescriptions = collectUnboundExports(unBound, checkPoint);

            for (ExportDescription exportDescription : exportDescriptions) {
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
     * Returns the exports of an unbound candidate. For an unbound host, the result also has the
     * exports that the fragments which can attach to the host add, see {@link
     * #collectAvailableFragments(BundleGeneration, Set)} and {@link
     * #collectFragmentExports(BundleGeneration, List)}.
     *
     * @param unBound the unbound candidate
     * @param checkPoint the check point of the resolver
     * @return a new list of the export descriptions
     */
    private static List<ExportDescription> collectUnboundExports(
            UnBound unBound, CheckPoint checkPoint) {
        Generation generation = unBound.getToBeResolved();
        List<ExportDescription> result =
                new ArrayList<>(generation.getArchiveStore().getExportDescriptions());

        if (generation instanceof BundleGeneration) {
            BundleGeneration host = (BundleGeneration) generation;
            List<FragmentGeneration> fragments =
                    collectAvailableFragments(host, checkPoint.getUnused());
            result.addAll(collectFragmentExports(host, fragments));
        }

        return result;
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
