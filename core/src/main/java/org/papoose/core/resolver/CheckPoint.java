// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import static org.papoose.core.util.Assert.assertTrue;

import org.papoose.core.BundleClassLoader;
import org.papoose.core.BundleGeneration;
import org.papoose.core.FragmentGeneration;
import org.papoose.core.Generation;
import org.papoose.core.Wire;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.descriptions.ImportDescription;
import org.papoose.core.descriptions.RequireDescription;
import org.papoose.core.descriptions.Visibility;
import org.papoose.core.util.ToStringCreator;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A state of the resolver search. A check point holds the current bound host, the resolved bound
 * hosts, and the unresolved candidates. It also holds the used candidate bundles and the unused
 * candidates. The current bound host is the host that the resolver tries to resolve.
 */
public class CheckPoint {
    private BoundHost resolving;
    private final List<BoundHost> resolved = new ArrayList<>();
    private final List<UnBound> unResolved = new ArrayList<>();

    private final Set<CandidateBundle> used = new HashSet<>();
    private final Set<Candidate> unused = new HashSet<>();
    private final Map<String, Candidate> singletons = new HashMap<>();

    /**
     * Creates a check point with one unbound candidate for a generation. This check point has no
     * current bound host.
     *
     * @param generation the generation to resolve
     * @param canonicalSet the candidates that start as unused. It must contain the unbound
     *     candidate for the generation. The constructor removes that candidate from the unused
     *     candidates.
     * @throws IncompatibleException never. This constructor declares the exception but does not
     *     throw it.
     */
    public CheckPoint(Generation generation, Set<Candidate> canonicalSet)
            throws IncompatibleException {
        assert generation != null;
        assert canonicalSet != null;

        assertTrue(unResolved.add(new UnBound(generation)));
        assertTrue(unused.addAll(canonicalSet));

        collectResolvedSingletons();

        // A candidate in the unresolved candidates is never in the unused candidates.
        assertTrue(unused.remove(new UnBound(generation)));
    }

    /**
     * Creates a check point with a bound host for a bundle generation and one import description.
     * The constructor adds a wiring to the bound host for each wire of the class loader of the
     * bundle generation, with the package name of the wire. Then it adds a wiring for each wire to
     * a package of a required bundle, if the bound host has no wiring for that package yet and the
     * bundle generation and its fragments do not export that package. The source of that wiring is
     * the generation that gives the package to the required bundle. If that generation is not in
     * the canonical set, the constructor adds no wiring for the package. The bound host records a
     * removed import for each package that the bundle generation or a fragment imports and exports,
     * if the class loader has no wire for the package. The constructor moves the bound host from
     * the unused candidates to the used candidate bundles, and removes each of its fragments that
     * is in the unused candidates.
     *
     * @param bundleGeneration the bundle generation of the bound host
     * @param importDescription the import description that supplies the imports of the bound host
     * @param canonicalSet the candidates that start as unused
     * @throws IncompatibleException if the bundle generation is a singleton and a different
     *     resolved generation in the canonical set is a singleton with the same symbolic name
     */
    public CheckPoint(
            BundleGeneration bundleGeneration,
            ImportDescription importDescription,
            Set<Candidate> canonicalSet)
            throws IncompatibleException {
        assert bundleGeneration != null;
        assert importDescription != null;
        assert canonicalSet != null;

        assertTrue(unused.addAll(canonicalSet));

        collectResolvedSingletons();

        try {
            resolving = new BoundHost(bundleGeneration, importDescription);

            Set<String> wired = new HashSet<>();
            BundleClassLoader bundleClassLoader = bundleGeneration.getClassLoader();
            for (Wire wire : bundleClassLoader.getWires()) {
                Candidate candidateBundle = findCandidate(wire.getBundleGeneration());
                ExportDescription exportDescription = wire.getExportDescription();
                CandidateWiring wiring =
                        new CandidateWiring(
                                wire.getPackageName(), exportDescription, candidateBundle);

                assertTrue(resolving.addWiring(wiring));
                wired.add(wire.getPackageName());
            }

            Set<String> ownExports = collectOwnExports(bundleGeneration);
            for (String packageName : collectOwnImports(bundleGeneration)) {
                if (ownExports.contains(packageName) && !wired.contains(packageName)) {
                    resolving.removeImport(packageName);
                }
            }

            for (Wire wire : bundleClassLoader.getRequiredBundles()) {
                if (ownExports.contains(wire.getPackageName())) {
                    continue;
                }

                BundleGeneration source = findPackageSource(wire);
                // A refresh can remove the generation from the resolver before it unresolves the
                // bundle generation of the bound host.
                if (!unused.contains(new Candidate(source))) {
                    continue;
                }

                Candidate candidateBundle = findCandidate(source);
                ExportDescription exportDescription = wire.getExportDescription();
                CandidateWiring wiring =
                        new CandidateWiring(
                                wire.getPackageName(), exportDescription, candidateBundle);

                resolving.addWiring(wiring);
            }
        } catch (IncompatibleException neverHappens) {
            assert false;
        }

        assertTrue(used.add(resolving));

        assertTrue(unused.remove(resolving));
        // An attached fragment that is uninstalled or is an old generation is not in the set.
        for (FragmentGeneration fragmentGeneration : resolving.getFragments()) {
            unused.remove(new Candidate(fragmentGeneration));
        }

        checkSingltonViolation(bundleGeneration);
    }

    /**
     * Returns the names of the packages that a bundle generation or one of its attached fragments
     * exports. Packages that the generation exports again from a required bundle are not in the
     * result.
     *
     * @param bundleGeneration the bundle generation
     * @return a new set of package names
     */
    private Set<String> collectOwnExports(BundleGeneration bundleGeneration) {
        List<ExportDescription> exports =
                new ArrayList<>(bundleGeneration.getArchiveStore().getExportDescriptions());
        for (FragmentGeneration fragment : resolving.getFragments()) {
            exports.addAll(fragment.getArchiveStore().getExportDescriptions());
        }

        Set<String> result = new HashSet<>();
        for (ExportDescription description : exports) {
            result.addAll(description.getPackageNames());
        }

        return result;
    }

    /**
     * Returns the names of the packages that a bundle generation or one of its attached fragments
     * imports with {@code Import-Package}.
     *
     * @param bundleGeneration the bundle generation
     * @return a new set of package names
     */
    private Set<String> collectOwnImports(BundleGeneration bundleGeneration) {
        List<ImportDescription> imports =
                new ArrayList<>(bundleGeneration.getArchiveStore().getImportDescriptions());
        for (FragmentGeneration fragment : resolving.getFragments()) {
            imports.addAll(fragment.getArchiveStore().getImportDescriptions());
        }

        Set<String> result = new HashSet<>();
        for (ImportDescription description : imports) {
            result.addAll(description.getPackageNames());
        }

        return result;
    }

    /**
     * Returns the generation that gives the package of a wire to a required bundle. If the required
     * bundle imports the package with the export description of the wire, that is the exporter of
     * the import. Otherwise it is the required bundle. A required bundle that a refresh unresolved
     * has no class loader, and the result is then the required bundle.
     *
     * @param wire the wire to a package of a required bundle
     * @return the generation that gives the package
     */
    private static BundleGeneration findPackageSource(Wire wire) {
        BundleGeneration requiredGeneration = wire.getBundleGeneration();
        BundleClassLoader requiredClassLoader = requiredGeneration.getClassLoader();
        if (requiredClassLoader == null) {
            return requiredGeneration;
        }

        for (Wire importWire : requiredClassLoader.getWires()) {
            if (importWire.getPackageName().equals(wire.getPackageName())
                    && importWire.getExportDescription() == wire.getExportDescription()) {
                return importWire.getBundleGeneration();
            }
        }

        return requiredGeneration;
    }

    private void collectResolvedSingletons() {
        for (Candidate candidate : unused) {
            Generation g = candidate.getGeneration();
            if (candidate instanceof Resolved && g.getArchiveStore().isSingleton()) {
                singletons.put(g.getSymbolicName(), candidate);
            }
        }
    }

    private Candidate findCandidate(BundleGeneration bundleGeneration) {
        for (Candidate candidate : unused) {
            if (candidate.getGeneration() == bundleGeneration) {
                return candidate;
            }
        }

        assert false;

        return null;
    }

    CheckPoint(CheckPoint checkPoint) {
        resolved.addAll(checkPoint.resolved);
        unResolved.addAll(checkPoint.unResolved);
        used.addAll(checkPoint.used);
        unused.addAll(checkPoint.unused);
        singletons.putAll(checkPoint.singletons);

        if (checkPoint.resolving != null) {
            resolving = new BoundHost(checkPoint.resolving);
            assertTrue(used.remove(resolving));
            assertTrue(used.add(resolving));

            for (CandidateBundle candidateBundle : used) {
                Set<CandidateWiring> replace = new HashSet<>();

                for (CandidateWiring wiring : candidateBundle.getWirings()) {
                    if (wiring.getCandidate().equals(resolving)) {
                        replace.add(new CandidateWiring(wiring, resolving));
                    }
                }

                for (CandidateWiring wiring : replace) {
                    candidateBundle.replaceCandidateWiring(wiring);
                }
            }
        }
    }

    /**
     * Returns the current bound host.
     *
     * @return the current bound host, or {@code null} if this check point has no current bound host
     */
    public BoundHost getResolving() {
        return resolving;
    }

    /**
     * Returns the bound host of this check point that is equal to a candidate. The method examines
     * the current bound host and the resolved bound hosts.
     *
     * @param candidate the candidate to find
     * @return the bound host that is equal to the candidate, or {@code null} if no bound host is
     *     equal to it
     */
    public BoundHost findBoundHost(Candidate candidate) {
        if (candidate.equals(resolving)) {
            return resolving;
        }

        for (BoundHost boundHost : resolved) {
            if (candidate.equals(boundHost)) {
                return boundHost;
            }
        }

        return null;
    }

    /**
     * Returns the resolved bound hosts. The caller gets the list that this check point holds, not a
     * copy.
     *
     * @return the resolved bound hosts
     */
    public List<BoundHost> getResolved() {
        return resolved;
    }

    /**
     * Returns the unresolved candidates. The caller gets the list that this check point holds, not
     * a copy.
     *
     * @return the unresolved candidates
     */
    public List<UnBound> getUnResolved() {
        return unResolved;
    }

    /**
     * Returns the used candidate bundles. The caller gets the set that this check point holds, not
     * a copy.
     *
     * @return the used candidate bundles
     */
    public Set<CandidateBundle> getUsed() {
        return used;
    }

    /**
     * Returns the unused candidates. The caller gets the set that this check point holds, not a
     * copy.
     *
     * @return the unused candidates
     */
    public Set<Candidate> getUnused() {
        return unused;
    }

    /**
     * Returns whether this check point has no unresolved candidates.
     *
     * @return {@code true} if the list of unresolved candidates is empty, {@code false} otherwise
     */
    public boolean isDone() {
        return unResolved.isEmpty();
    }

    /**
     * Reads the first unresolved candidate and returns this check point. This method does not
     * change this check point.
     *
     * @return this check point
     */
    public CheckPoint nextBundle() {
        UnBound next = unResolved.get(0);
        // TODO NOT DONE HERE!!
        //        resolving = new BoundHost(next.)

        return this;
    }

    /**
     * Adds the current bound host to the resolved bound hosts, and then clears the current bound
     * host. If this check point has no current bound host, this method does nothing.
     */
    public void resolveCompleted() {
        if (resolving != null) {
            resolved.add(resolving);
            resolving = null;
        }
    }

    /**
     * Creates a copy of this check point in which the current bound host requires a resolved host.
     * This method marks the required bundle as a re-export if the visibility of the require
     * description is {@link Visibility#REEXPORT}. This method does not change the used and unused
     * candidates.
     *
     * @param resolvedHost the resolved host to require
     * @param requireDescription the require description of the required bundle
     * @return the new check point
     * @throws IncompatibleException if the current bound host is incompatible with its fragments
     */
    public CheckPoint newCheckPointUsed(
            Resolved resolvedHost, RequireDescription requireDescription)
            throws IncompatibleException {
        CheckPoint checkPoint = new CheckPoint(this);

        boolean reExport = isReExport(requireDescription);
        checkPoint
                .getResolving()
                .addCandidateRequiredBundle(new RequiredBundleWrapper(resolvedHost, reExport));

        return checkPoint;
    }

    /**
     * Creates a copy of this check point in which the current bound host requires a resolved host.
     * This method marks the required bundle as a re-export if the visibility of the require
     * description is {@link Visibility#REEXPORT}. This method moves the resolved host from the
     * unused candidates to the used candidate bundles.
     *
     * @param resolvedHost the resolved host to require
     * @param requireDescription the require description of the required bundle
     * @return the new check point
     * @throws IncompatibleException if the current bound host is incompatible with its fragments
     */
    public CheckPoint newCheckPointUnused(
            Resolved resolvedHost, RequireDescription requireDescription)
            throws IncompatibleException {
        CheckPoint checkPoint = new CheckPoint(this);

        boolean reExport = isReExport(requireDescription);
        checkPoint
                .getResolving()
                .addCandidateRequiredBundle(new RequiredBundleWrapper(resolvedHost, reExport));
        assertTrue(checkPoint.getUsed().add(resolvedHost));
        assertTrue(checkPoint.getUnused().remove(resolvedHost));

        return checkPoint;
    }

    /**
     * Creates a copy of this check point in which the current bound host requires a bound host of
     * this resolve. This method marks the required bundle as a re-export if the visibility of the
     * require description is {@link Visibility#REEXPORT}. This method does not change the used and
     * unused candidates.
     *
     * @param bound the bound host to require
     * @param requireDescription the require description of the required bundle
     * @return the new check point
     * @throws IncompatibleException if the current bound host is incompatible with its fragments
     */
    public CheckPoint newCheckPoint(BoundHost bound, RequireDescription requireDescription)
            throws IncompatibleException {
        CheckPoint checkPoint = new CheckPoint(this);

        boolean reExport = isReExport(requireDescription);
        checkPoint
                .getResolving()
                .addCandidateRequiredBundle(new RequiredBundleWrapper(bound, reExport));

        return checkPoint;
    }

    /**
     * Creates a copy of this check point in which the current bound host requires an unbound
     * candidate. This method marks the required bundle as a re-export if the visibility of the
     * require description is {@link Visibility#REEXPORT}. This method moves the unbound candidate
     * from the unused candidates to the unresolved candidates.
     *
     * @param unBound the unbound candidate to require. Its generation must be a {@link
     *     BundleGeneration}.
     * @param requiredBundle the require description of the required bundle
     * @return the new check point
     */
    public CheckPoint newCheckPoint(UnBound unBound, RequireDescription requiredBundle) {
        CheckPoint checkPoint = new CheckPoint(this);

        boolean reExport = isReExport(requiredBundle);
        try {
            checkPoint
                    .getResolving()
                    .addCandidateRequiredBundle(new RequiredBundleWrapper(unBound, reExport));
        } catch (IncompatibleException neverHappens) {
            // The bound host declares the exception for a required bundle but does not throw it.
            assert false;
        }
        assertTrue(checkPoint.unResolved.add(unBound));
        assertTrue(checkPoint.unused.remove(unBound));

        return checkPoint;
    }

    /**
     * Creates a copy of this check point in which the current bound host requires an unresolved
     * candidate. This method marks the required bundle as a re-export if the visibility of the
     * require description is {@link Visibility#REEXPORT}. The candidate stays in the unresolved
     * candidates.
     *
     * @param unBound the unresolved candidate to require. Its generation must be a {@link
     *     BundleGeneration}.
     * @param requireDescription the require description of the required bundle
     * @return the new check point
     * @throws IncompatibleException if the current bound host is incompatible with its fragments
     */
    public CheckPoint newCheckPointUnresolved(
            UnBound unBound, RequireDescription requireDescription) throws IncompatibleException {
        CheckPoint checkPoint = new CheckPoint(this);

        boolean reExport = isReExport(requireDescription);
        checkPoint
                .getResolving()
                .addCandidateRequiredBundle(new RequiredBundleWrapper(unBound, reExport));

        return checkPoint;
    }

    private static boolean isReExport(RequireDescription requireDescription) {
        return requireDescription.getVisibility() == Visibility.REEXPORT;
    }

    // add a wire to the bundle being resolved
    /**
     * Creates a copy of this check point in which the current bound host has an added candidate
     * wiring.
     *
     * @param candidateWiring the candidate wiring to add
     * @return the new check point
     */
    public CheckPoint newCheckPoint(CandidateWiring candidateWiring) {
        CheckPoint checkPoint = new CheckPoint(this);

        assertTrue(checkPoint.resolving.addCandidateWiring(candidateWiring));

        return checkPoint;
    }

    // add a wire to the bundle being resolved
    // move resolved to used
    /**
     * Creates a copy of this check point in which the current bound host has an added candidate
     * wiring. This method moves the resolved candidate bundle from the unused candidates to the
     * used candidate bundles.
     *
     * @param candidateWiring the candidate wiring to add
     * @param resolved the resolved candidate bundle to move to the used candidate bundles
     * @return the new check point
     */
    public CheckPoint newCheckPoint(CandidateWiring candidateWiring, Resolved resolved) {
        CheckPoint checkPoint = new CheckPoint(this);

        assertTrue(checkPoint.resolving.addCandidateWiring(candidateWiring));
        assertTrue(checkPoint.used.add(resolved));
        assertTrue(checkPoint.unused.remove(resolved));

        return checkPoint;
    }

    // add a wire to the bundle being resolved
    // move the unbound to to be resolved
    // add the unbound to used
    /**
     * Creates a copy of this check point in which the current bound host has an added candidate
     * wiring. This method moves the unbound candidate from the unused candidates to the unresolved
     * candidates.
     *
     * @param candidateWiring the candidate wiring to add
     * @param unBound the unbound candidate to move to the unresolved candidates
     * @return the new check point
     */
    public CheckPoint newCheckPoint(CandidateWiring candidateWiring, UnBound unBound) {
        CheckPoint checkPoint = new CheckPoint(this);

        assertTrue(checkPoint.resolving.addCandidateWiring(candidateWiring));
        assertTrue(checkPoint.unResolved.add(unBound));
        assertTrue(checkPoint.unused.remove(unBound));

        return checkPoint;
    }

    /**
     * Creates a copy of this check point with a new current bound host for a host and its
     * fragments. If this check point has a current bound host, this method adds that bound host to
     * the resolved bound hosts of the copy. This method adds the new bound host to the used
     * candidate bundles, and moves its fragments from the unused candidates to the used candidate
     * bundles. The host must not be in the unused candidates. A singleton host blocks each other
     * singleton with the same symbolic name in the copy.
     *
     * @param host the host bundle generation
     * @param fragments the fragment generations to bind to the host
     * @return the new check point
     * @throws IncompatibleException if the host is incompatible with its fragments, or if the host
     *     is a singleton and a different resolved or bound generation in this check point is a
     *     singleton with the same symbolic name
     */
    public CheckPoint newCheckPoint(BundleGeneration host, List<FragmentGeneration> fragments)
            throws IncompatibleException {
        CheckPoint checkPoint = new CheckPoint(this);

        assert host != null;
        assert fragments != null;

        if (checkPoint.resolving != null) {
            checkPoint.resolved.add(checkPoint.resolving);
        }

        checkPoint.resolving = new BoundHost(host, fragments);

        assertTrue(checkPoint.used.add(checkPoint.resolving));

        for (FragmentGeneration fragmentGeneration : fragments) {
            assertTrue(checkPoint.unused.remove(new Candidate(fragmentGeneration)));
        }

        checkPoint.checkSingltonViolation(host);

        if (host.getArchiveStore().isSingleton()) {
            checkPoint.singletons.put(host.getSymbolicName(), checkPoint.resolving);
        }

        return checkPoint;
    }

    // remove overlapping import
    /**
     * Creates a copy of this check point in which the current bound host records the package name
     * of an import as a removed import.
     *
     * @param targetImport the import to record as removed
     * @return the new check point
     */
    public CheckPoint newCheckPoint(ImportDescriptionWrapper targetImport) {
        CheckPoint checkPoint = new CheckPoint(this);

        assertTrue(checkPoint.getResolving().removeImport(targetImport.getPackageName()));

        return checkPoint;
    }

    /**
     * Creates a copy of this check point for a resolved host and a fragment generation.
     *
     * @param resolvedHost the resolved host
     * @param fragmentGeneration the fragment generation
     * @return the new check point
     * @throws IncompatibleException if the host is incompatible with the fragment
     */
    public CheckPoint newCheckPoint(Resolved resolvedHost, FragmentGeneration fragmentGeneration)
            throws IncompatibleException {
        CheckPoint checkPoint = new CheckPoint(this);

        return checkPoint; // TODO: Implement this method.
    }

    /**
     * Creates a copy of this check point for an unbound candidate and a fragment generation.
     *
     * @param unBound the unbound candidate
     * @param fragmentGeneration the fragment generation
     * @return the new check point
     * @throws IncompatibleException if the host is incompatible with the fragment
     */
    public CheckPoint newCheckPoint(UnBound unBound, FragmentGeneration fragmentGeneration)
            throws IncompatibleException {
        CheckPoint checkPoint = new CheckPoint(this);

        return checkPoint; // TODO: Implement this method.
    }

    /**
     * Creates a copy of this check point for a bound host and a fragment generation.
     *
     * @param bound the bound host
     * @param fragmentGeneration the fragment generation
     * @return the new check point
     * @throws IncompatibleException if the host is incompatible with the fragment
     */
    public CheckPoint newCheckPoint(BoundHost bound, FragmentGeneration fragmentGeneration)
            throws IncompatibleException {
        CheckPoint checkPoint = new CheckPoint(this);

        return checkPoint; // TODO: Implement this method.
    }

    private void checkSingltonViolation(BundleGeneration bundleGeneration)
            throws IncompatibleException {
        if (!bundleGeneration.getArchiveStore().isSingleton()) {
            return;
        }

        Candidate singleton = singletons.get(bundleGeneration.getSymbolicName());
        if (singleton != null && singleton.getGeneration() != bundleGeneration) {
            throw new IncompatibleException(
                    "Singleton already exists for symbolic name "
                            + bundleGeneration.getSymbolicName());
        }
    }

    @Override
    public String toString() {
        ToStringCreator creator = new ToStringCreator(this);

        creator.append("resolving", resolving);
        creator.append("resolved", resolved);
        creator.append("unResolved", unResolved);
        creator.append("used", used);
        creator.append("unused", unused);

        return creator.toString();
    }
}
