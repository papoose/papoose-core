// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import org.papoose.core.BundleGeneration;
import org.papoose.core.FragmentGeneration;
import org.papoose.core.Wire;
import org.papoose.core.util.ToStringCreator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** A bundle that can be resolved with a particular set of wires and list of required bundles. */
public class Solution {
    private final BundleGeneration bundle;
    private final List<FragmentGeneration> fragments;
    private final Set<Wire> wires;
    private final List<RequiredBundleWrapper> requiredBundles;
    private final Set<BundleGeneration> requiredGenerations;
    private final Set<BundleGeneration> reExportedGenerations;

    /**
     * Creates a solution. The solution keeps unmodifiable copies of the fragment list, the wire set
     * and the required bundle list.
     *
     * @param bundle the bundle generation that this solution resolves
     * @param fragments the fragments to attach to the bundle
     * @param wires the wires for the package imports of the bundle
     * @param requiredBundles the wires to the packages of the required bundles
     * @throws IllegalArgumentException if an argument is {@code null}
     */
    public Solution(
            BundleGeneration bundle,
            List<FragmentGeneration> fragments,
            Set<Wire> wires,
            List<RequiredBundleWrapper> requiredBundles) {
        this(
                bundle,
                fragments,
                wires,
                requiredBundles,
                generations(requiredBundles, false),
                generations(requiredBundles, true));
    }

    private static Set<BundleGeneration> generations(
            List<RequiredBundleWrapper> requiredBundles, boolean reExportsOnly) {
        if (requiredBundles == null) {
            throw new IllegalArgumentException("Required bundles cannot be null");
        }

        Set<BundleGeneration> result = new LinkedHashSet<>();
        for (RequiredBundleWrapper wrapper : requiredBundles) {
            if (!reExportsOnly || wrapper.isReExport()) {
                Wire wire = wrapper.getWire();
                result.add(wire.getBundleGeneration());
            }
        }
        return result;
    }

    /**
     * Creates a solution with the required generations in search order. A required generation can
     * have no package wires of its own.
     *
     * @param bundle the bundle generation that this solution resolves
     * @param fragments the fragments to attach to the bundle
     * @param wires the wires for the package imports of the bundle
     * @param requiredBundles the wires to the packages of the required bundles
     * @param requiredGenerations the generations that the bundle requires
     * @param reExportedGenerations the generations that the bundle re-exports, in re-export order
     * @throws IllegalArgumentException if an argument is {@code null}
     */
    public Solution(
            BundleGeneration bundle,
            List<FragmentGeneration> fragments,
            Set<Wire> wires,
            List<RequiredBundleWrapper> requiredBundles,
            Set<BundleGeneration> requiredGenerations,
            Set<BundleGeneration> reExportedGenerations) {
        if (bundle == null) {
            throw new IllegalArgumentException("Bundle cannot be null");
        }
        if (fragments == null) {
            throw new IllegalArgumentException("Fragments cannot be null");
        }
        if (wires == null) {
            throw new IllegalArgumentException("Wires cannot be null");
        }
        if (requiredBundles == null) {
            throw new IllegalArgumentException("Required bundles cannot be null");
        }
        if (requiredGenerations == null || reExportedGenerations == null) {
            throw new IllegalArgumentException("Required generations cannot be null");
        }

        this.bundle = bundle;
        this.fragments = Collections.unmodifiableList(new ArrayList<>(fragments));
        this.wires = Collections.unmodifiableSet(new HashSet<>(wires));
        this.requiredBundles = Collections.unmodifiableList(new ArrayList<>(requiredBundles));
        this.requiredGenerations =
                Collections.unmodifiableSet(new LinkedHashSet<>(requiredGenerations));
        this.reExportedGenerations =
                Collections.unmodifiableSet(new LinkedHashSet<>(reExportedGenerations));
    }

    /**
     * Returns the bundle generation that this solution resolves.
     *
     * @return the bundle generation
     */
    public BundleGeneration getBundle() {
        return bundle;
    }

    /**
     * Returns the fragments to attach to the bundle.
     *
     * @return an unmodifiable list of the fragments
     */
    public List<FragmentGeneration> getFragments() {
        return fragments;
    }

    /**
     * Returns the wires for the package imports of the bundle.
     *
     * @return an unmodifiable set of the wires
     */
    public Set<Wire> getWires() {
        return wires;
    }

    /**
     * Returns the wires to the packages of the required bundles.
     *
     * @return an unmodifiable list of the required bundle wires
     */
    public List<RequiredBundleWrapper> getRequiredBundles() {
        return requiredBundles;
    }

    /**
     * Returns the required generations, including the generations that export no packages.
     *
     * @return an unmodifiable set in search order
     */
    public Set<BundleGeneration> getRequiredGenerations() {
        return requiredGenerations;
    }

    /**
     * Returns the generations that this bundle re-exports.
     *
     * @return an unmodifiable set in re-export order
     */
    public Set<BundleGeneration> getReExportedGenerations() {
        return reExportedGenerations;
    }

    @Override
    public String toString() {
        ToStringCreator creator = new ToStringCreator(this);

        creator.append("bundle", bundle);
        creator.append("fragments", fragments);
        creator.append("wires", wires);
        creator.append("requiredBundles", requiredBundles);

        return creator.toString();
    }

    /**
     * A wire to one package of a required bundle, with the re-export flag of the Require-Bundle
     * description.
     */
    public static class RequiredBundleWrapper {
        private final Wire wire;
        private final boolean reExport;

        /**
         * Creates a wrapper for a wire to a package of a required bundle.
         *
         * @param wire the wire to the package, which must not be {@code null}
         * @param reExport true if the bundle re-exports the package
         */
        public RequiredBundleWrapper(Wire wire, boolean reExport) {
            assert wire != null;

            this.wire = wire;
            this.reExport = reExport;
        }

        /**
         * Returns the wire to the package of the required bundle.
         *
         * @return the wire
         */
        public Wire getWire() {
            return wire;
        }

        /**
         * Returns whether the bundle re-exports the package. The bundle manager adds the package of
         * a re-exported wire to the exported packages of the bundle.
         *
         * @return true if the bundle re-exports the package, false otherwise
         */
        public boolean isReExport() {
            return reExport;
        }
    }
}
