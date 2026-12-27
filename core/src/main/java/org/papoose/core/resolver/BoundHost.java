// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import org.osgi.framework.Constants;
import org.papoose.core.BundleGeneration;
import org.papoose.core.FragmentGeneration;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.descriptions.ImportDescription;
import org.papoose.core.descriptions.RequireDescription;
import org.papoose.core.util.ResolverUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A candidate bundle for a host bundle generation and the fragment generations that are bound to
 * the host.
 */
public class BoundHost extends UnResolved implements CandidateBundle {
    private final BundleGeneration bundleGeneration;
    private final List<FragmentGeneration> fragments;
    private final List<ImportDescriptionWrapper> imports = new ArrayList<>();
    private final Set<ExportDescriptionWrapper> exports = new HashSet<>();
    private final List<RequireDescription> requireDescriptions = new ArrayList<>();
    private final Set<CandidateWiring> wirings = new HashSet<>();
    private final Set<CandidateWiring> candidateWirings = new HashSet<>();
    private final List<RequiredBundleWrapper> candidateRequiredBundles = new ArrayList<>();
    private final Set<String> removeImports = new HashSet<>();
    private final Set<String> removeExports = new HashSet<>();

    /**
     * Creates a bound host for a host bundle generation and its fragments. The constructor collects
     * the imports and exports of the host and of the fragments. It also collects the require
     * descriptions of the host, and then the require descriptions of each fragment in list order.
     * The constructor skips a require description of a fragment if an earlier require description
     * has the same symbolic name, an equal {@code bundle-version} range, the same visibility and
     * the same resolution.
     *
     * @param bundleGeneration the host bundle generation
     * @param fragments the fragment generations to bind to the host
     * @throws IncompatibleException if a require description of a fragment has the same symbolic
     *     name as an earlier require description and a different {@code bundle-version} range
     */
    public BoundHost(BundleGeneration bundleGeneration, List<FragmentGeneration> fragments)
            throws IncompatibleException {
        super(bundleGeneration);

        assert bundleGeneration != null;
        assert fragments != null;

        this.bundleGeneration = bundleGeneration;
        this.fragments = Collections.unmodifiableList(new ArrayList<>(fragments));

        this.requireDescriptions.addAll(
                bundleGeneration.getArchiveStore().getRequireDescriptions());
        for (FragmentGeneration fragment : fragments) {
            for (RequireDescription description :
                    fragment.getArchiveStore().getRequireDescriptions()) {
                if (!isPresent(description)) {
                    requireDescriptions.add(description);
                }
            }
        }

        initializeImports();
        initializeExports();
    }

    /**
     * Returns whether the require descriptions already have a description with the same symbolic
     * name, an equal {@code bundle-version} range, the same visibility and the same resolution.
     *
     * @param target the require description of a fragment
     * @return {@code true} if an equal require description is present
     * @throws IncompatibleException if a require description with the same symbolic name has a
     *     different {@code bundle-version} range
     */
    private boolean isPresent(RequireDescription target) throws IncompatibleException {
        Object targetRange = target.getParameters().get(Constants.BUNDLE_VERSION_ATTRIBUTE);

        for (RequireDescription description : requireDescriptions) {
            if (!description.getSymbolName().equals(target.getSymbolName())) {
                continue;
            }

            Object range = description.getParameters().get(Constants.BUNDLE_VERSION_ATTRIBUTE);
            if (!Objects.equals(range, targetRange)) {
                throw new IncompatibleException(
                        "Fragment requires bundle "
                                + target.getSymbolName()
                                + " with a different version range");
            }

            if (description.getVisibility() == target.getVisibility()
                    && description.getResolution() == target.getResolution()) {
                return true;
            }
        }

        return false;
    }

    /**
     * Creates a copy of a bound host. The copy holds new collections with the same contents as the
     * collections of the given bound host.
     *
     * @param candidateBundle the bound host to copy
     */
    public BoundHost(BoundHost candidateBundle) {
        super(candidateBundle.getBundleGeneration());

        this.bundleGeneration = candidateBundle.getBundleGeneration();
        this.fragments =
                Collections.unmodifiableList(new ArrayList<>(candidateBundle.getFragments()));
        this.imports.addAll(candidateBundle.getImports());
        this.exports.addAll(candidateBundle.getExports());
        this.requireDescriptions.addAll(candidateBundle.getRequireDescriptions());
        this.wirings.addAll(candidateBundle.getWirings());
        this.candidateWirings.addAll(candidateBundle.getCandidateWirings());
        this.candidateRequiredBundles.addAll(candidateBundle.getCandidateRequiredBundles());
        this.removeImports.addAll(candidateBundle.getRemoveImports());
        this.removeExports.addAll(candidateBundle.getRemoveExports());
    }

    /**
     * Creates a bound host for a bundle generation and one import description. The bound host uses
     * the fragments of the bundle generation. The imports of the bound host are the package names
     * of the import description.
     *
     * @param generation the host bundle generation
     * @param importDescription the import description that supplies the imports
     * @throws IncompatibleException if the host is incompatible with its fragments
     */
    public BoundHost(BundleGeneration generation, ImportDescription importDescription)
            throws IncompatibleException {
        super(generation);

        this.bundleGeneration = generation;
        this.fragments = Collections.unmodifiableList(new ArrayList<>(generation.getFragments()));
        this.requireDescriptions.addAll(
                bundleGeneration.getArchiveStore().getRequireDescriptions());

        for (String packageName : importDescription.getPackageNames()) {
            this.imports.add(new ImportDescriptionWrapper(packageName, importDescription));
        }

        initializeExports();
    }

    public BundleGeneration getBundleGeneration() {
        return bundleGeneration;
    }

    public List<FragmentGeneration> getFragments() {
        return fragments;
    }

    public List<ImportDescriptionWrapper> getImports() {
        return imports;
    }

    public Set<ExportDescriptionWrapper> getExports() {
        return Collections.unmodifiableSet(exports);
    }

    /**
     * Returns the require descriptions of the host. The caller gets the list that this bound host
     * holds, not a copy.
     *
     * @return the require descriptions of the host
     */
    public List<RequireDescription> getRequireDescriptions() {
        return requireDescriptions;
    }

    /**
     * Adds a candidate required bundle and collects the exports of this bound host again. The new
     * exports include the exports of each candidate required bundle that re-exports its packages.
     *
     * @param candidate the candidate required bundle to add
     * @throws IncompatibleException if the host is incompatible with its fragments
     */
    public void addCandidateRequiredBundle(RequiredBundleWrapper candidate)
            throws IncompatibleException {
        candidateRequiredBundles.add(candidate);
        initializeExports();
    }

    @Override
    public boolean addCandidateWiring(CandidateWiring candidateWiring) {
        return candidateWirings.add(candidateWiring);
    }

    @Override
    public boolean replaceCandidateWiring(CandidateWiring candidateWiring) {
        return candidateWirings.remove(candidateWiring) && candidateWirings.add(candidateWiring);
    }

    /**
     * Adds a wiring to this bound host. This method does not add the wiring to the candidate
     * wirings.
     *
     * @param candidateWiring the wiring to add
     * @return {@code true} if the wirings did not already contain an equal wiring, {@code false}
     *     otherwise
     */
    public boolean addWiring(CandidateWiring candidateWiring) {
        return wirings.add(candidateWiring);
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

    public List<RequiredBundleWrapper> getCandidateRequiredBundles() {
        return Collections.unmodifiableList(candidateRequiredBundles);
    }

    /**
     * Records a package name as a removed import. When assertions are enabled, this method fails if
     * an import of this bound host has the package name.
     *
     * @param importPackageName the package name to record
     * @return {@code true} if the removed imports did not already contain the package name, {@code
     *     false} otherwise
     */
    public boolean removeImport(String importPackageName) {
        assert importPackageName != null;

        for (ImportDescriptionWrapper description : imports) {
            if (description.getPackageName().equals(importPackageName)) {
                assert false;
            }
        }

        return removeImports.add(importPackageName);
    }

    /**
     * Returns the package names of the removed imports.
     *
     * @return an unmodifiable set of the package names of the removed imports
     */
    public Set<String> getRemoveImports() {
        return Collections.unmodifiableSet(removeImports);
    }

    /**
     * Removes the export that contains a package name, and records the package name as a removed
     * export. If no export contains the package name, this method records nothing.
     *
     * @param exportPackageName the package name of the export to remove
     * @return {@code true} if this method removed an export and the removed exports did not already
     *     contain the package name, {@code false} otherwise
     */
    public boolean removeExport(String exportPackageName) {
        assert exportPackageName != null;

        ExportDescriptionWrapper target = null;

        done:
        for (ExportDescriptionWrapper description : exports) {
            for (String packageName : description.getExportDescription().getPackageNames()) {
                if (packageName.equals(exportPackageName)) {
                    target = description;
                    break done;
                }
            }
        }

        return exports.remove(target) && removeExports.add(exportPackageName);
    }

    /**
     * Returns the package names of the removed exports.
     *
     * @return an unmodifiable set of the package names of the removed exports
     */
    public Set<String> getRemoveExports() {
        return Collections.unmodifiableSet(removeExports);
    }

    /**
     * TODO: There will be overlap here
     *
     * @throws IncompatibleException if the host is incompatible with its fragments
     */
    private void initializeImports() throws IncompatibleException {
        Map<String, List<ImportDescription>> descriptions = new HashMap<>();

        for (ImportDescription description :
                getBundleGeneration().getArchiveStore().getImportDescriptions()) {
            for (String packageName : description.getPackageNames()) {
                List<ImportDescription> list = descriptions.get(packageName);
                if (list == null) {
                    descriptions.put(packageName, list = new ArrayList<>());
                }
                if (!list.contains(description)) {
                    list.add(description);
                }
            }
        }

        for (FragmentGeneration fragmentGeneration : fragments) {
            for (ImportDescription description :
                    fragmentGeneration.getArchiveStore().getImportDescriptions()) {
                for (String packageName : description.getPackageNames()) {
                    List<ImportDescription> list = descriptions.get(packageName);
                    if (list == null) {
                        descriptions.put(packageName, list = new ArrayList<>());
                    }
                    if (!list.contains(description)) {
                        list.add(description);
                    }
                }
            }
        }

        for (Map.Entry<String, List<ImportDescription>> byPackage : descriptions.entrySet()) {
            String packageName = byPackage.getKey();
            for (ImportDescription description : byPackage.getValue()) {
                imports.add(new ImportDescriptionWrapper(packageName, description));
            }
        }
    }

    /**
     * TODO: There will be overlap here
     *
     * @throws IncompatibleException if the host is incompatible with its fragments
     */
    private void initializeExports() throws IncompatibleException {
        exports.clear();

        Map<String, List<ExportDescription>> descriptions = new HashMap<>();
        Set<ExportDescription> set = new HashSet<>();

        for (ExportDescription description :
                getBundleGeneration().getArchiveStore().getExportDescriptions()) {
            for (String packageName : description.getPackageNames()) {
                List<ExportDescription> list = descriptions.get(packageName);
                if (list == null) {
                    descriptions.put(packageName, list = new ArrayList<>());
                }
                if (!list.contains(description)) {
                    list.add(description);
                }
                if (!set.contains(description)) {
                    set.add(description);
                }
            }
        }

        for (RequiredBundleWrapper bundleWrapper : candidateRequiredBundles) {
            if (bundleWrapper.isReExport()) {
                BundleGeneration requiredBundle = bundleWrapper.getBundleGeneration();
                for (ExportDescription description :
                        requiredBundle.getArchiveStore().getExportDescriptions()) {
                    for (String packageName : description.getPackageNames()) {
                        List<ExportDescription> list = descriptions.get(packageName);
                        if (list == null) {
                            descriptions.put(packageName, list = new ArrayList<>());
                        }
                        if (!list.contains(description)) {
                            list.add(description);
                        }
                        if (!set.contains(description)) {
                            set.add(description);
                        }
                    }
                }
            }
        }

        for (ExportDescription description :
                ResolverUtils.collectFragmentExports(getBundleGeneration(), fragments)) {
            for (String packageName : description.getPackageNames()) {
                List<ExportDescription> list = descriptions.get(packageName);
                if (list == null) {
                    descriptions.put(packageName, list = new ArrayList<>());
                }
                if (!list.contains(description)) {
                    list.add(description);
                }
                if (!set.contains(description)) {
                    set.add(description);
                }
            }
        }

        for (ExportDescription description : set) {
            exports.add(new ExportDescriptionWrapper(description, this));
        }
    }

    @Override
    @SuppressWarnings({"CloneDoesntCallSuperClone"})
    public Object clone() throws CloneNotSupportedException {
        return new BoundHost(this);
    }
}
