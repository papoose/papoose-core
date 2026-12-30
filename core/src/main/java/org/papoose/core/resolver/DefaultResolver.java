// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import static org.papoose.core.util.Assert.assertTrue;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.PackagePermission;
import org.osgi.framework.Version;
import org.papoose.core.BundleClassLoader;
import org.papoose.core.BundleGeneration;
import org.papoose.core.FragmentGeneration;
import org.papoose.core.FrameworkExtensionGeneration;
import org.papoose.core.Generation;
import org.papoose.core.Papoose;
import org.papoose.core.PapooseException;
import org.papoose.core.VersionRange;
import org.papoose.core.Wire;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.descriptions.ImportDescription;
import org.papoose.core.descriptions.RequireDescription;
import org.papoose.core.descriptions.Resolution;
import org.papoose.core.spi.Resolver;
import org.papoose.core.spi.Solution;
import org.papoose.core.util.BundleUtils;
import org.papoose.core.util.ResolverUtils;
import org.papoose.core.util.Util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/** */
public class DefaultResolver implements Resolver {
    private static final String CLASS_NAME = DefaultResolver.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final Object lock = new Object();
    private final Set<Generation> bundles = new HashSet<>();
    private final Map<String, List<BundleGeneration>> indexByPackage = new HashMap<>();
    private Papoose framework;

    /** {@inheritDoc} */
    public void start(Papoose framework) throws PapooseException {
        if (framework == null) {
            LOGGER.warning("Framework cannot be null");
            throw new IllegalArgumentException("Framework cannot be null");
        }

        synchronized (lock) {
            if (this.framework != null) {
                LOGGER.warning("Framework has already started");
                throw new IllegalStateException("Framework has already started");
            }

            this.framework = framework;
        }
    }

    /** {@inheritDoc} */
    public void stop() {
        synchronized (lock) {
            if (this.framework == null) {
                LOGGER.warning("Framework has already stopped");
                throw new IllegalStateException("Framework has already stopped");
            }

            bundles.clear();
            indexByPackage.clear();
            framework = null;
        }
    }

    /** {@inheritDoc} */
    public void added(Generation generation) {
        synchronized (lock) {
            if (this.framework == null) {
                IllegalStateException ise = new IllegalStateException("Framework has not started");
                LOGGER.warning("Framework has not started");
                LOGGER.throwing(CLASS_NAME, "stop", ise);
                throw ise;
            }

            bundles.add(generation);

            if (generation instanceof BundleGeneration) {
                LOGGER.finest("Bundle is an regular bundleGeneration");

                for (ExportDescription exportDescription :
                        generation.getArchiveStore().getExportDescriptions()) {
                    LOGGER.log(Level.FINEST, "Indexing", exportDescription);

                    for (String packageName : exportDescription.getPackageNames()) {
                        List<BundleGeneration> bundleList = indexByPackage.get(packageName);
                        if (bundleList == null) {
                            indexByPackage.put(packageName, bundleList = new ArrayList<>());
                        }

                        bundleList.add((BundleGeneration) generation);
                    }
                }
            }
        }
    }

    /** {@inheritDoc} */
    public void removed(Generation generation) {
        synchronized (lock) {
            if (this.framework == null) {
                IllegalStateException ise = new IllegalStateException("Framework has not started");
                LOGGER.warning("Framework has not started");
                LOGGER.throwing(CLASS_NAME, "stop", ise);
                throw ise;
            }

            bundles.remove(generation);

            if (generation instanceof BundleGeneration) {
                LOGGER.finest("Bundle is a regular bundleGeneration");

                BundleGeneration bundle = (BundleGeneration) generation;
                for (ExportDescription exportDescription :
                        bundle.getArchiveStore().getExportDescriptions()) {
                    for (String packageName : exportDescription.getPackageNames()) {
                        List<BundleGeneration> bundleList = indexByPackage.get(packageName);
                        if (bundleList == null) {
                            continue;
                        }

                        bundleList.remove(bundle);

                        if (bundleList.isEmpty()) {
                            indexByPackage.remove(packageName);
                        }
                    }
                }
            }
        }
    }

    /** {@inheritDoc} */
    public Set<Solution> resolve(Generation generation) throws BundleException {
        if (generation == null) {
            throw new IllegalArgumentException("Bundle cannot be null");
        }

        synchronized (lock) {
            if (!bundles.contains(generation)) {
                throw new IllegalArgumentException(
                        "Bundle does not belong to this framework instance");
            }
            if (generation.getState() != Bundle.INSTALLED) {
                throw new BundleException("Bundle not in INSTALLED STATE");
            }
            if (framework == null) {
                throw new IllegalStateException("Framework has not started");
            }

            BundleUtils.processNativeCodeDescriptions(framework, generation.getArchiveStore());

            Set<Generation> usable = withSatisfiedNativeCode();
            Set<Candidate> canonicalSet = ResolverUtils.collectCanonicalSet(usable);

            CheckPoint result = null;
            try {
                result = doResolve(new CheckPoint(generation, canonicalSet));
            } catch (IncompatibleException ie) {
                LOGGER.log(Level.FINEST, "Incompatible collection of host and fragments", ie);
            }

            if (result == null) {
                throw new BundleException(
                        "No consistent solution set found for " + generation.getBundleController());
            }

            Set<Solution> solutions = extractSolutions(result);

            return solutions;
        }
    }

    @Override
    public Set<Solution> resolve(
            BundleGeneration bundleGeneration, ImportDescription importDescription)
            throws BundleException {
        if (bundleGeneration == null) {
            throw new IllegalArgumentException("Bundle cannot be null");
        }
        if (importDescription == null) {
            throw new IllegalArgumentException("ImportDescription cannot be null");
        }

        synchronized (lock) {
            if (!bundles.contains(bundleGeneration)) {
                throw new IllegalArgumentException(
                        "Bundle does not belong to this framework instance");
            }
            if ((bundleGeneration.getState() & (Bundle.INSTALLED | Bundle.UNINSTALLED)) != 0) {
                throw new BundleException("Bundle not already resolved");
            }
            if (framework == null) {
                throw new IllegalStateException("Framework has not started");
            }

            Set<Generation> usable = withSatisfiedNativeCode();
            Set<Candidate> canonicalSet = ResolverUtils.collectCanonicalSet(usable);
            CheckPoint result = null;

            try {
                result =
                        doResolveBundle(
                                new CheckPoint(bundleGeneration, importDescription, canonicalSet));
            } catch (IncompatibleException ie) {
                LOGGER.log(Level.FINEST, "Incompatible collection of host and fragments", ie);
            }

            if (result == null) {
                throw new BundleException("No consistent solution set found");
            }

            result.resolveCompleted();

            Set<Solution> solutions = extractSolutions(result);

            return solutions;
        }
    }

    /**
     * Returns the known generations without each generation in the {@code INSTALLED} state whose
     * native code clause cannot be selected or whose selected libraries are missing. For each other
     * generation in the {@code INSTALLED} state, the method gives the selected native code clause
     * to its archive store.
     *
     * @return a new set of generations
     */
    private Set<Generation> withSatisfiedNativeCode() {
        assert Thread.holdsLock(lock);

        Set<Generation> result = new HashSet<>();

        for (Generation generation : bundles) {
            if (generation.getState() == Bundle.INSTALLED) {
                try {
                    BundleUtils.processNativeCodeDescriptions(
                            framework, generation.getArchiveStore());
                } catch (BundleException be) {
                    LOGGER.log(Level.FINEST, "Native code of generation not satisfied", be);
                    continue;
                }
            }
            result.add(generation);
        }

        return result;
    }

    private static Set<Solution> extractSolutions(CheckPoint result) {
        Set<Solution> solutions = new HashSet<>();
        Map<BundleGeneration, BoundHost> hosts = new IdentityHashMap<>();
        for (BoundHost host : result.getResolved()) {
            hosts.put(host.getBundleGeneration(), host);
        }

        for (BoundHost candidateBundle : result.getResolved()) {
            Set<Wire> wires = new HashSet<>();

            for (CandidateWiring candidateWiring : candidateBundle.getCandidateWirings()) {
                wires.add(
                        new Wire(
                                candidateWiring.getPackageName(),
                                candidateWiring.getExportDescription(),
                                (BundleGeneration) candidateWiring.getCandidate().getGeneration()));
            }

            BundleGeneration bundle = candidateBundle.getBundleGeneration();

            // A private path can reach a generation before a path that re-exports it.
            Set<BundleGeneration> required = new LinkedHashSet<>();
            Set<BundleGeneration> reExported = new LinkedHashSet<>();
            required.add(bundle);
            reExported.add(bundle);
            for (RequiredBundleWrapper requiredBundle :
                    candidateBundle.getCandidateRequiredBundles()) {
                BundleGeneration generation = requiredBundle.getBundleGeneration();
                collectRequired(hosts, generation, required);
                if (requiredBundle.isReExport()) {
                    collectRequired(hosts, generation, reExported);
                }
            }
            required.remove(bundle);
            reExported.remove(bundle);

            List<Solution.RequiredBundleWrapper> requiredBundles = new ArrayList<>();
            for (BundleGeneration generation : required) {
                boolean reExport = reExported.contains(generation);
                BoundHost host = hosts.get(generation);
                addRequiredBundleWires(host, generation, reExport, requiredBundles);
            }

            List<FragmentGeneration> fragments =
                    new ArrayList<>(candidateBundle.getFragments().size());

            for (FragmentGeneration boundFragment : candidateBundle.getFragments()) {
                fragments.add(boundFragment);
            }

            solutions.add(
                    new Solution(bundle, fragments, wires, requiredBundles, required, reExported));
        }

        return solutions;
    }

    private static void collectRequired(
            Map<BundleGeneration, BoundHost> hosts,
            BundleGeneration generation,
            Set<BundleGeneration> visited) {
        if (!visited.add(generation)) {
            return;
        }

        // The bound host for a dynamic import has no Require-Bundle descriptions.
        BundleClassLoader loader = generation.getClassLoader();
        if (loader != null) {
            visited.addAll(loader.getReExportedGenerations());
            return;
        }

        BoundHost host = hosts.get(generation);
        if (host == null) {
            return;
        }

        for (RequiredBundleWrapper required : host.getCandidateRequiredBundles()) {
            if (required.isReExport()) {
                collectRequired(hosts, required.getBundleGeneration(), visited);
            }
        }
    }

    private static void addRequiredBundleWires(
            BoundHost requiredHost,
            BundleGeneration bundleGeneration,
            boolean reExport,
            List<Solution.RequiredBundleWrapper> requiredBundles) {
        List<ExportDescription> descriptions =
                new ArrayList<>(bundleGeneration.getArchiveStore().getExportDescriptions());
        List<FragmentGeneration> requiredFragments =
                requiredHost == null
                        ? bundleGeneration.getFragments()
                        : requiredHost.getFragments();
        List<ExportDescription> fragmentExports =
                ResolverUtils.collectFragmentExports(bundleGeneration, requiredFragments);
        descriptions.addAll(fragmentExports);

        for (ExportDescription description : descriptions) {
            for (String packageName : description.getPackageNames()) {
                ExportDescription imported =
                        findImportedExport(requiredHost, bundleGeneration, packageName);
                ExportDescription wired = imported == null ? description : imported;
                Wire wire = new Wire(packageName, wired, bundleGeneration);
                requiredBundles.add(new Solution.RequiredBundleWrapper(wire, reExport));
            }
        }
    }

    /**
     * Returns the export description that a bundle generation imports a package from. A requiring
     * bundle gets this export description for the package in place of the export description of the
     * bundle generation.
     *
     * @param boundHost the bound host of the bundle generation, or {@code null} if the resolve does
     *     not bind the bundle generation
     * @param bundleGeneration the bundle generation
     * @param packageName the name of the package
     * @return the export description, or {@code null} if the bundle generation does not import the
     *     package
     */
    private static ExportDescription findImportedExport(
            BoundHost boundHost, BundleGeneration bundleGeneration, String packageName) {
        if (boundHost != null) {
            for (CandidateWiring wiring : boundHost.getWirings()) {
                if (wiring.getPackageName().equals(packageName)) {
                    return wiring.getExportDescription();
                }
            }

            return null;
        }

        BundleClassLoader classLoader = bundleGeneration.getClassLoader();
        if (classLoader == null) {
            return null;
        }

        for (Wire wire : classLoader.getWires()) {
            if (wire.getPackageName().equals(packageName)) {
                return wire.getExportDescription();
            }
        }

        return null;
    }

    /**
     * Dispatches and builds bound candidates TODO: This is probably a recursion point as we pull in
     * other unresolved bundles
     *
     * @param checkPoint current state in search space
     * @return a checkpoint with a set of solutions
     */
    private CheckPoint doResolve(CheckPoint checkPoint) {
        assert Thread.holdsLock(lock);

        List<UnBound> unResolved = checkPoint.getUnResolved();

        CheckPoint result = checkPoint;
        if (!unResolved.isEmpty()) {
            UnBound unbound = unResolved.remove(0);
            Generation generation = unbound.getToBeResolved();

            if (generation instanceof BundleGeneration) {
                BundleGeneration host = (BundleGeneration) generation;
                List<FragmentGeneration> availableFragments =
                        ResolverUtils.collectAvailableFragments(host, checkPoint.getUnused());
                Set<FragmentGeneration> wiredFragments =
                        collectWiredFragments(host, unbound, availableFragments, checkPoint);
                if (wiredFragments == null) {
                    return null;
                }

                result = null;
                for (List<FragmentGeneration> fragments : Util.combinations(availableFragments)) {
                    if (!fragments.containsAll(wiredFragments)) {
                        continue;
                    }

                    try {
                        result = doResolveBundle(checkPoint.newCheckPoint(host, fragments));
                    } catch (IncompatibleException ie) {
                        LOGGER.log(
                                Level.FINEST, "Incompatible collection of host and fragments", ie);
                    }

                    if (result != null) {
                        break;
                    }
                }
            } else if (generation instanceof FragmentGeneration) {
                FragmentGeneration fragmentGeneration = (FragmentGeneration) generation;
                List<Candidate> hostCandidates =
                        ResolverUtils.collectAvailableHosts((FragmentGeneration) generation);

                if (hostCandidates.isEmpty()) {
                    return null;
                }

                for (Candidate hostCandidate : hostCandidates) {
                    if (hostCandidate instanceof Resolved) {
                        try {
                            Resolved resolvedHost = (Resolved) hostCandidate;
                            result =
                                    doResolveBundle(
                                            checkPoint.newCheckPoint(
                                                    resolvedHost, fragmentGeneration));
                        } catch (IncompatibleException ie) {
                            LOGGER.log(
                                    Level.FINEST,
                                    "Incompatible collection of host and fragments",
                                    ie);
                        }
                    } else if (hostCandidate instanceof UnBound) {
                        UnBound unBound = (UnBound) hostCandidate;

                        try {
                            result =
                                    doResolveBundle(
                                            checkPoint.newCheckPoint(unBound, fragmentGeneration));
                        } catch (IncompatibleException ie) {
                            LOGGER.log(
                                    Level.FINEST,
                                    "Incompatible collection of host and fragments",
                                    ie);
                        }
                    } else {
                        try {
                            BoundHost bound = (BoundHost) hostCandidate;
                            result =
                                    doResolveBundle(
                                            checkPoint.newCheckPoint(bound, fragmentGeneration));
                        } catch (IncompatibleException ie) {
                            LOGGER.log(
                                    Level.FINEST,
                                    "Incompatible collection of host and fragments",
                                    ie);
                        }
                    }

                    if (result != null) {
                        break;
                    }
                }
            } else if (generation instanceof FrameworkExtensionGeneration) {
            }

            if (result != null) {
                result.resolveCompleted();
            }
        }

        return result;
    }

    /**
     * Returns the fragments whose exports a candidate wiring of the check point uses through an
     * unbound host. A binding of the host must include each of these fragments.
     *
     * @param host the bundle generation of the unbound host
     * @param unbound the unbound host
     * @param fragments the fragments that can attach to the host
     * @param checkPoint the check point of the resolver
     * @return a new set of the fragments, or {@code null} if a candidate wiring uses an export
     *     through the unbound host that neither the host nor one of the fragments declares
     */
    private static Set<FragmentGeneration> collectWiredFragments(
            BundleGeneration host,
            UnBound unbound,
            List<FragmentGeneration> fragments,
            CheckPoint checkPoint) {
        List<ExportDescription> hostExports = host.getArchiveStore().getExportDescriptions();

        List<BoundHost> boundHosts = new ArrayList<>(checkPoint.getResolved());
        if (checkPoint.getResolving() != null) {
            boundHosts.add(checkPoint.getResolving());
        }

        Set<FragmentGeneration> result = new HashSet<>();
        for (BoundHost boundHost : boundHosts) {
            for (CandidateWiring wiring : boundHost.getCandidateWirings()) {
                if (!unbound.equals(wiring.getCandidate())) {
                    continue;
                }

                ExportDescription description = wiring.getExportDescription();
                boolean declared = declares(hostExports, description);
                for (FragmentGeneration fragment : fragments) {
                    List<ExportDescription> fragmentExports =
                            fragment.getArchiveStore().getExportDescriptions();
                    if (declares(fragmentExports, description)) {
                        result.add(fragment);
                        declared = true;
                    }
                }

                if (!declared) {
                    return null;
                }
            }
        }

        return result;
    }

    private static boolean declares(
            List<ExportDescription> descriptions, ExportDescription description) {
        for (ExportDescription candidate : descriptions) {
            if (candidate == description) {
                return true;
            }
        }

        return false;
    }

    /**
     * Iterate through the set of unresolved candidates
     *
     * @param checkPoint the checkpoint to iterate agaisnt
     * @return a checkpoint with a set of solutions or <code>null</code> if no solutions can be
     *     found
     */
    private CheckPoint doResolveBundle(CheckPoint checkPoint) {
        assert checkPoint != null;
        assert checkPoint.getResolving() != null;

        while ((checkPoint = resolveRequiredBundles(checkPoint)) != null && !checkPoint.isDone()) {
            checkPoint = checkPoint.nextBundle();
        }

        return checkPoint;
    }

    private CheckPoint resolveRequiredBundles(CheckPoint checkPoint) {
        List<RequireDescription> requireDescriptions =
                checkPoint.getResolving().getRequireDescriptions();

        if (!requireDescriptions.isEmpty()) {
            RequireDescription requireDescription = requireDescriptions.remove(0);

            if (ResolverUtils.isRequirePermitted(requireDescription, checkPoint)) {
                CheckPoint result = resolveRequiredBundle(checkPoint, requireDescription);
                if (result != null) {
                    return result;
                }
            }

            if (requireDescription.getResolution() == Resolution.MANDATORY) {
                return null;
            }

            return resolveRequiredBundles(checkPoint);
        }

        return resolveWires(checkPoint);
    }

    /**
     * Tries each eligible candidate for a require description of the current bound host, and
     * continues the resolve with the first candidate that gives a solution. The method tries the
     * used candidates, then the unused candidates, and then the unresolved candidates.
     *
     * @param checkPoint the check point of the resolver
     * @param requireDescription the require description of the current bound host
     * @return the check point of the solution, or {@code null} if no candidate gives a solution
     */
    private CheckPoint resolveRequiredBundle(
            CheckPoint checkPoint, RequireDescription requireDescription) {
        CheckPoint result = null;

        for (CandidateBundle candidate :
                ResolverUtils.collectEligibleBundlesFromUsed(requireDescription, checkPoint)) {
            if (candidate instanceof Resolved) {
                try {
                    Resolved resolvedHost = (Resolved) candidate;
                    CheckPoint next =
                            checkPoint.newCheckPointUsed(resolvedHost, requireDescription);
                    result = resolveRequiredBundles(next);
                } catch (IncompatibleException ie) {
                    LOGGER.log(
                            Level.FINEST,
                            "Incompatible collection of host and required bundle",
                            ie);
                }
            } else if (candidate instanceof UnBound) {
                assert false;
            } else {
                try {
                    BoundHost bound = (BoundHost) candidate;
                    CheckPoint next = checkPoint.newCheckPoint(bound, requireDescription);
                    result = resolveRequiredBundles(next);
                } catch (IncompatibleException ie) {
                    LOGGER.log(
                            Level.FINEST,
                            "Incompatible collection of host and required bundle",
                            ie);
                }
            }

            if (result != null) {
                return result;
            }
        }

        for (Candidate candidate :
                ResolverUtils.collectEligibleBundlesFromUnused(requireDescription, checkPoint)) {
            if (candidate instanceof Resolved) {
                try {
                    Resolved resolvedHost = (Resolved) candidate;
                    CheckPoint next =
                            checkPoint.newCheckPointUnused(resolvedHost, requireDescription);
                    result = resolveRequiredBundles(next);
                } catch (IncompatibleException ie) {
                    LOGGER.log(
                            Level.FINEST,
                            "Incompatible collection of host and required bundle",
                            ie);
                }
            } else if (candidate instanceof UnBound) {
                UnBound unBound = (UnBound) candidate;
                CheckPoint next = checkPoint.newCheckPoint(unBound, requireDescription);
                result = resolveRequiredBundles(next);
            } else {
                assert false;
            }

            if (result != null) {
                return result;
            }
        }

        for (UnBound unBound :
                ResolverUtils.collectEligibleBundlesFromUnresolved(
                        requireDescription, checkPoint)) {
            try {
                CheckPoint next = checkPoint.newCheckPointUnresolved(unBound, requireDescription);
                result = resolveRequiredBundles(next);
            } catch (IncompatibleException ie) {
                LOGGER.log(Level.FINEST, "Incompatible collection of host and required bundle", ie);
            }

            if (result != null) {
                return result;
            }
        }

        return null;
    }

    private CheckPoint resolveWires(CheckPoint checkPoint) {
        assert checkPoint != null;
        assert checkPoint.getResolving() != null;

        List<ImportDescriptionWrapper> imports = checkPoint.getResolving().getImports();

        if (!imports.isEmpty()) {
            ImportDescriptionWrapper targetImport = imports.remove(0);

            // A host and its fragments can import the same package. All of these imports use
            // the one wiring that the first of them got.
            CandidateWiring existing = findCandidateWiring(checkPoint, targetImport);
            if (existing != null) {
                ExportDescriptionWrapper existingExport =
                        new ExportDescriptionWrapper(
                                existing.getExportDescription(), existing.getCandidate());
                if (!matches(targetImport, existingExport)) {
                    return null;
                }
                return resolveWires(checkPoint);
            }

            boolean importExportOverlap = false;

            found:
            for (ExportDescriptionWrapper exportDescriptionWrapper :
                    checkPoint.getResolving().getExports()) {
                for (String exportPackage :
                        exportDescriptionWrapper.getExportDescription().getPackageNames()) {
                    if (targetImport.getPackageName().equals(exportPackage)) {
                        importExportOverlap = true;
                        break found;
                    }
                }
            }

            for (ExportDescriptionWrapper candidateExport :
                    ResolverUtils.collectEligibleExportsFromUsed(targetImport, checkPoint)) {
                if (matches(targetImport, candidateExport)
                        && isPermitted(checkPoint, targetImport, candidateExport)) {
                    // add a wire to the bundle being resolved
                    CandidateWiring candidateWiring =
                            new CandidateWiring(
                                    targetImport.getPackageName(),
                                    candidateExport.getExportDescription(),
                                    candidateExport.getCandidate());
                    CheckPoint next = checkPoint.newCheckPoint(candidateWiring);

                    if (isConsistent(next, next.getResolving())) {
                        CheckPoint result = resolveWires(next);

                        if (result != null) {
                            if (importExportOverlap) {
                                BoundHost importer =
                                        result.findBoundHost(checkPoint.getResolving());
                                importer.removeExport(targetImport.getPackageName());
                            }
                            return result;
                        }
                    }
                }
            }

            for (ExportDescriptionWrapper candidateExport :
                    ResolverUtils.collectEligibleExportsFromUnused(targetImport, checkPoint)) {
                if (matches(targetImport, candidateExport)
                        && isPermitted(checkPoint, targetImport, candidateExport)) {
                    Candidate candidate = candidateExport.getCandidate();
                    if (candidate instanceof Resolved) {
                        CandidateWiring candidateWiring =
                                new CandidateWiring(
                                        targetImport.getPackageName(),
                                        candidateExport.getExportDescription(),
                                        candidateExport.getCandidate());
                        Resolved resolved = (Resolved) candidate;

                        // add a wire to the bundle being resolved
                        // move resolved to used
                        CheckPoint next = checkPoint.newCheckPoint(candidateWiring, resolved);

                        if (isConsistent(next, next.getResolving())) {
                            CheckPoint result = resolveWires(next);

                            if (result != null) {
                                if (importExportOverlap) {
                                    BoundHost importer =
                                            result.findBoundHost(checkPoint.getResolving());
                                    assertTrue(
                                            importer.removeExport(targetImport.getPackageName()));
                                }
                                return result;
                            }
                        }
                    } else {
                        CandidateWiring candidateWiring =
                                new CandidateWiring(
                                        targetImport.getPackageName(),
                                        candidateExport.getExportDescription(),
                                        candidateExport.getCandidate());
                        UnBound unBound = (UnBound) candidate;

                        // add a wire to the bundle being resolved
                        // move the unbound to to be resolved
                        // add the unbound to used
                        CheckPoint next = checkPoint.newCheckPoint(candidateWiring, unBound);

                        if (isConsistent(next, next.getResolving())) {
                            CheckPoint result = resolveWires(next);

                            if (result != null) {
                                if (importExportOverlap) {
                                    BoundHost importer =
                                            result.findBoundHost(checkPoint.getResolving());
                                    assertTrue(
                                            importer.removeExport(targetImport.getPackageName()));
                                }
                                return result;
                            }
                        }
                    }
                }
            }

            for (ExportDescriptionWrapper candidateExport :
                    ResolverUtils.collectEligibleExportsFromUnresolved(targetImport, checkPoint)) {
                if (matches(targetImport, candidateExport)
                        && isPermitted(checkPoint, targetImport, candidateExport)) {
                    Candidate candidate = candidateExport.getCandidate();
                    if (candidate instanceof Resolved) {
                        assert false;
                    } else {
                        CandidateWiring candidateWiring =
                                new CandidateWiring(
                                        targetImport.getPackageName(),
                                        candidateExport.getExportDescription(),
                                        candidateExport.getCandidate());

                        // add a wire to the bundle being resolved
                        // move the unbound to to be resolved
                        // add the unbound to used
                        CheckPoint next = checkPoint.newCheckPoint(candidateWiring);

                        if (isConsistent(next, next.getResolving())) {
                            CheckPoint result = resolveWires(next);

                            if (result != null) {
                                if (importExportOverlap) {
                                    BoundHost importer =
                                            result.findBoundHost(checkPoint.getResolving());
                                    assertTrue(
                                            importer.removeExport(targetImport.getPackageName()));
                                }
                                return result;
                            }
                        }
                    }
                }
            }

            if (importExportOverlap) {
                CheckPoint result = resolveWires(checkPoint.newCheckPoint(targetImport));

                if (result != null) {
                    return result;
                }
            }

            if (targetImport.isMandatory()) {
                // todo this got printed even though the package got wired.
                // Add some more extensive logic of remove it all together
                //                if (packageName.startsWith("javax.") ||
                // packageName.startsWith("org.osgi."))
                //                {
                //                    if (LOGGER.isLoggable(Level.WARNING)) LOGGER.warning("Unable
                // to find a wire for " + packageName + ".  Adding it to
                // org.osgi.framework.system.packages or org.osgi.framework.bootdelegation might
                // solve this problem");
                //                }

                return null;
            } else {
                return resolveWires(checkPoint);
            }
        } else if (!checkPoint.isDone()) {
            return doResolve(checkPoint);
        }

        return isConsistent(checkPoint) ? checkPoint : null;
    }

    /**
     * Returns the candidate wiring of the current bound host for the package of an import.
     *
     * @param checkPoint the check point
     * @param targetImport the import
     * @return the candidate wiring, or {@code null} if the current bound host has no candidate
     *     wiring for the package
     */
    private static CandidateWiring findCandidateWiring(
            CheckPoint checkPoint, ImportDescriptionWrapper targetImport) {
        String packageName = targetImport.getPackageName();

        for (CandidateWiring wiring : checkPoint.getResolving().getCandidateWirings()) {
            if (packageName.equals(wiring.getPackageName())) {
                return wiring;
            }
        }

        return null;
    }

    /**
     * Returns whether each bound host of a check point is consistent. The method examines the
     * current bound host and the resolved bound hosts.
     *
     * @param checkPoint the check point
     * @return {@code true} if no bound host has a wiring that conflicts with an implied constraint
     * @see #isConsistent(CheckPoint, BoundHost)
     */
    private static boolean isConsistent(CheckPoint checkPoint) {
        BoundHost resolving = checkPoint.getResolving();
        if (resolving != null && !isConsistent(checkPoint, resolving)) {
            return false;
        }

        for (BoundHost boundHost : checkPoint.getResolved()) {
            if (!isConsistent(checkPoint, boundHost)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns whether the implied constraints of the wirings of a bound host agree with the wirings
     * of that bound host. The implied constraints of a wiring follow the {@code uses} directive of
     * the export of the wiring, and then the {@code uses} directives of the exports that the used
     * packages come from. A constraint conflicts if the bound host has a wiring for the same
     * package to a different generation.
     *
     * @param checkPoint the check point that holds the bound hosts of the current resolve
     * @param boundHost the bound host to examine
     * @return {@code true} if no wiring of the bound host conflicts with an implied constraint
     */
    private static boolean isConsistent(CheckPoint checkPoint, BoundHost boundHost) {
        Set<CandidateWiring> wirings = boundHost.getWirings();
        Map<String, Generation> wired = new HashMap<>();
        for (CandidateWiring wiring : wirings) {
            wired.put(wiring.getPackageName(), wiring.getCandidate().getGeneration());
        }
        addOwnExports(boundHost, wired);

        for (CandidateWiring wiring : wirings) {
            Set<ExportDescription> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            Generation exporter = wiring.getCandidate().getGeneration();

            if (!isConsistent(
                    checkPoint, wiring.getExportDescription(), exporter, wired, visited)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Adds each package that the host or a fragment of the host exports to a map of wired packages,
     * with the host as its source. The method skips a removed export, a package that the map
     * already has, and a package that the host or a fragment imports, unless the import is removed.
     * The import of such a package can get a wiring later in the resolve.
     *
     * @param boundHost the bound host
     * @param wired the map from package name to the generation that the bound host gets the package
     *     from
     */
    private static void addOwnExports(BoundHost boundHost, Map<String, Generation> wired) {
        BundleGeneration host = boundHost.getBundleGeneration();
        List<ExportDescription> exports =
                new ArrayList<>(host.getArchiveStore().getExportDescriptions());
        List<ImportDescription> imports =
                new ArrayList<>(host.getArchiveStore().getImportDescriptions());
        for (FragmentGeneration fragment : boundHost.getFragments()) {
            exports.addAll(fragment.getArchiveStore().getExportDescriptions());
            imports.addAll(fragment.getArchiveStore().getImportDescriptions());
        }

        Set<String> imported = new HashSet<>();
        for (ImportDescription description : imports) {
            imported.addAll(description.getPackageNames());
        }
        imported.removeAll(boundHost.getRemoveImports());

        Set<String> removedExports = boundHost.getRemoveExports();
        for (ExportDescription description : exports) {
            for (String packageName : description.getPackageNames()) {
                if (!removedExports.contains(packageName) && !imported.contains(packageName)) {
                    wired.putIfAbsent(packageName, host);
                }
            }
        }
    }

    private static boolean isConsistent(
            CheckPoint checkPoint,
            ExportDescription exportDescription,
            Generation exporter,
            Map<String, Generation> wired,
            Set<ExportDescription> visited) {
        if (!visited.add(exportDescription)) {
            return true;
        }

        for (String packageName : exportDescription.getUses()) {
            ImpliedSource source = findImpliedSource(checkPoint, exporter, packageName);
            if (source == null) {
                continue;
            }

            Generation generation = wired.get(packageName);
            if (generation != null && generation != source.generation) {
                return false;
            }

            if (!isConsistent(
                    checkPoint, source.exportDescription, source.generation, wired, visited)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns the export that an exporter uses for a package. That is the export of the wire of the
     * exporter for the package. If the exporter has no such wire, it is the export of the package
     * by the exporter itself or by one of its fragments.
     *
     * @param checkPoint the check point that holds the bound hosts of the current resolve
     * @param exporter the exporter
     * @param packageName the name of the used package
     * @return the source of the package, or {@code null} if the exporter does not import or export
     *     the package, or if the resolver has not wired the import of the package yet
     */
    private static ImpliedSource findImpliedSource(
            CheckPoint checkPoint, Generation exporter, String packageName) {
        if (!(exporter instanceof BundleGeneration)) {
            return null;
        }
        BundleGeneration bundleGeneration = (BundleGeneration) exporter;

        BoundHost boundHost = findBoundHost(checkPoint, bundleGeneration);
        if (boundHost != null) {
            for (CandidateWiring wiring : boundHost.getWirings()) {
                if (packageName.equals(wiring.getPackageName())) {
                    Generation generation = wiring.getCandidate().getGeneration();
                    return new ImpliedSource(wiring.getExportDescription(), generation);
                }
            }

            if (imports(bundleGeneration, packageName)
                    && !boundHost.getRemoveImports().contains(packageName)) {
                return null;
            }
            return findOwnExport(bundleGeneration, boundHost.getFragments(), packageName);
        }

        if (bundleGeneration.getState() != Bundle.INSTALLED) {
            BundleClassLoader classLoader = bundleGeneration.getClassLoader();
            if (classLoader != null) {
                for (Wire wire : classLoader.getWires()) {
                    if (packageName.equals(wire.getPackageName())) {
                        return new ImpliedSource(
                                wire.getExportDescription(), wire.getBundleGeneration());
                    }
                }
            }
            return findOwnExport(bundleGeneration, bundleGeneration.getFragments(), packageName);
        }

        if (imports(bundleGeneration, packageName)) {
            return null;
        }
        return findOwnExport(bundleGeneration, bundleGeneration.getFragments(), packageName);
    }

    private static BoundHost findBoundHost(
            CheckPoint checkPoint, BundleGeneration bundleGeneration) {
        BoundHost resolving = checkPoint.getResolving();
        if (resolving != null && resolving.getBundleGeneration() == bundleGeneration) {
            return resolving;
        }

        for (BoundHost boundHost : checkPoint.getResolved()) {
            if (boundHost.getBundleGeneration() == bundleGeneration) {
                return boundHost;
            }
        }

        return null;
    }

    private static boolean imports(BundleGeneration bundleGeneration, String packageName) {
        for (ImportDescription description :
                bundleGeneration.getArchiveStore().getImportDescriptions()) {
            if (description.getPackageNames().contains(packageName)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Returns the export of a package by a host or by one of its fragments. The host is the source
     * of an export that a fragment declares.
     *
     * @param bundleGeneration the host
     * @param fragments the fragments of the host
     * @param packageName the name of the package
     * @return the export and the host, or {@code null} if neither the host nor a fragment exports
     *     the package
     */
    private static ImpliedSource findOwnExport(
            BundleGeneration bundleGeneration,
            List<FragmentGeneration> fragments,
            String packageName) {
        List<ExportDescription> exports =
                new ArrayList<>(bundleGeneration.getArchiveStore().getExportDescriptions());
        for (FragmentGeneration fragment : fragments) {
            exports.addAll(fragment.getArchiveStore().getExportDescriptions());
        }

        for (ExportDescription description : exports) {
            if (description.getPackageNames().contains(packageName)) {
                return new ImpliedSource(description, bundleGeneration);
            }
        }

        return null;
    }

    /** An export and the generation that declares it. */
    private static final class ImpliedSource {
        private final ExportDescription exportDescription;
        private final Generation generation;

        private ImpliedSource(ExportDescription exportDescription, Generation generation) {
            this.exportDescription = exportDescription;
            this.generation = generation;
        }
    }

    @SuppressWarnings({"deprecation"})
    private static boolean isPermitted(
            CheckPoint checkPoint,
            ImportDescriptionWrapper targetImport,
            ExportDescriptionWrapper candidateExport) {
        Generation importer = checkPoint.getResolving().getBundleGeneration();
        String packageName = targetImport.getPackageName();
        Generation exporter = candidateExport.getCandidate().getGeneration();

        return isPermitted(importer, packageName, exporter);
    }

    /**
     * Returns whether the package permissions allow a wire for a package from an importer to an
     * exporter. The exporter must have {@code PackagePermission[<package>, EXPORTONLY]}. The
     * importer must have {@code PackagePermission[<package>, IMPORT]} for the bundle of the
     * exporter, except for a package that starts with {@code java.}.
     *
     * @param importer the generation that imports the package
     * @param packageName the name of the package
     * @param exporter the generation that exports the package
     * @return {@code true} if both generations have the package permissions
     */
    static boolean isPermitted(Generation importer, String packageName, Generation exporter) {
        PackagePermission exportPermission =
                new PackagePermission(packageName, PackagePermission.EXPORTONLY);
        if (!exporter.hasPermission(exportPermission)) {
            return false;
        }

        if (packageName.startsWith("java.")) {
            return true;
        }

        Bundle exportingBundle = exporter.getBundleController();
        PackagePermission importPermission =
                new PackagePermission(packageName, exportingBundle, PackagePermission.IMPORT);

        return importer.hasPermission(importPermission);
    }

    private static boolean matches(
            ImportDescriptionWrapper targetImport, ExportDescriptionWrapper candidateExport) {
        String importPackage = targetImport.getPackageName();
        Map<String, Object> importParameters = targetImport.getImportDescription().getParameters();
        ExportDescription exportDescription = candidateExport.getExportDescription();
        Map<String, Object> exportParameters = exportDescription.getParameters();

        for (String exportPackage : exportDescription.getPackageNames()) {
            if (importPackage.equals(exportPackage)) {
                if (importParameters.containsKey(Constants.VERSION_ATTRIBUTE)) {
                    VersionRange range =
                            (VersionRange) importParameters.get(Constants.VERSION_ATTRIBUTE);
                    if (!range.includes(
                            (Version) exportParameters.get(Constants.VERSION_ATTRIBUTE))) {
                        return false;
                    }
                }
                if (importParameters.containsKey(Constants.PACKAGE_SPECIFICATION_VERSION)) {
                    VersionRange range =
                            (VersionRange)
                                    importParameters.get(Constants.PACKAGE_SPECIFICATION_VERSION);
                    if (!range.includes(
                            (Version) exportParameters.get(Constants.VERSION_ATTRIBUTE))) {
                        return false;
                    }
                }
                if (importParameters.containsKey(Constants.BUNDLE_SYMBOLICNAME_ATTRIBUTE)) {
                    String symbolicName =
                            (String) importParameters.get(Constants.BUNDLE_SYMBOLICNAME_ATTRIBUTE);
                    if (!symbolicName.equals(
                            candidateExport.getCandidate().getGeneration().getSymbolicName())) {
                        return false;
                    }
                }
                if (importParameters.containsKey(Constants.BUNDLE_VERSION_ATTRIBUTE)) {
                    VersionRange range =
                            (VersionRange) importParameters.get(Constants.BUNDLE_VERSION_ATTRIBUTE);
                    if (!range.includes(
                            candidateExport.getCandidate().getGeneration().getVersion())) {
                        return false;
                    }
                }

                Set<String> importKeys = new HashSet<>(importParameters.keySet());
                importKeys.removeAll(
                        Arrays.asList(
                                Constants.VERSION_ATTRIBUTE,
                                Constants.PACKAGE_SPECIFICATION_VERSION,
                                Constants.BUNDLE_SYMBOLICNAME_ATTRIBUTE,
                                Constants.BUNDLE_VERSION_ATTRIBUTE,
                                Constants.MANDATORY_DIRECTIVE));
                importKeys.removeAll(exportDescription.getMandatory());

                for (String importKey : importKeys) {
                    if (!exportParameters.containsKey(importKey)
                            || !importParameters
                                    .get(importKey)
                                    .equals(exportParameters.get(importKey))) {
                        return false;
                    }
                }

                Set<String> declaredAttributes =
                        targetImport.getImportDescription().getDeclaredAttributes();
                for (String mandatoryExportKey : exportDescription.getMandatory()) {
                    String key = mandatoryExportKey.trim();
                    if (!declaredAttributes.contains(key) || !importParameters.containsKey(key)) {
                        return false;
                    }

                    if (!attributeMatches(importParameters.get(key), exportParameters.get(key))) {
                        return false;
                    }
                }

                return true;
            }
        }

        return false;
    }

    /**
     * Returns whether the value of an import attribute matches the value of an export attribute. A
     * version range matches a version that it includes. Other values match if they are equal.
     *
     * @param importValue the value of the import attribute
     * @param exportValue the value of the export attribute, or {@code null}
     * @return {@code true} if the values match
     */
    private static boolean attributeMatches(Object importValue, Object exportValue) {
        if (importValue instanceof VersionRange && exportValue instanceof Version) {
            return ((VersionRange) importValue).includes((Version) exportValue);
        }
        return importValue.equals(exportValue);
    }
}
