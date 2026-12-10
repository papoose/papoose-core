// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.papoose.core.BundleGeneration;
import org.papoose.core.FragmentGeneration;
import org.papoose.core.Wire;
import org.papoose.core.util.ToStringCreator;

/**
 * A bundle that can be resolved with a particular set of wires and list of
 * required bundles.
 */
public class Solution
{
    private final BundleGeneration bundle;
    private final List<FragmentGeneration> fragments;
    private final Set<Wire> wires;
    private final List<RequiredBundleWrapper> requiredBundles;

    public Solution(BundleGeneration bundle, List<FragmentGeneration> fragments, Set<Wire> wires, List<RequiredBundleWrapper> requiredBundles)
    {
        if (bundle == null) throw new IllegalArgumentException("Bundle cannot be null");
        if (fragments == null) throw new IllegalArgumentException("Fragments cannot be null");
        if (wires == null) throw new IllegalArgumentException("Wires cannot be null");
        if (requiredBundles == null) throw new IllegalArgumentException("Required bundles cannot be null");

        this.bundle = bundle;
        this.fragments = Collections.unmodifiableList(new ArrayList<FragmentGeneration>(fragments));
        this.wires = Collections.unmodifiableSet(new HashSet<Wire>(wires));
        this.requiredBundles = Collections.unmodifiableList(new ArrayList<RequiredBundleWrapper>(requiredBundles));
    }

    public BundleGeneration getBundle()
    {
        return bundle;
    }

    public List<FragmentGeneration> getFragments()
    {
        return fragments;
    }

    public Set<Wire> getWires()
    {
        return wires;
    }

    public List<RequiredBundleWrapper> getRequiredBundles()
    {
        return requiredBundles;
    }

    @Override
    public String toString()
    {
        ToStringCreator creator = new ToStringCreator(this);

        creator.append("bundle", bundle);
        creator.append("fragments", fragments);
        creator.append("wires", wires);
        creator.append("requiredBundles", requiredBundles);

        return creator.toString();
    }

    public static class RequiredBundleWrapper
    {
        private final Wire wire;
        private final boolean reExport;

        public RequiredBundleWrapper(Wire wire, boolean reExport)
        {
            assert wire != null;

            this.wire = wire;
            this.reExport = reExport;
        }

        public Wire getWire()
        {
            return wire;
        }

        public boolean isReExport()
        {
            return reExport;
        }
    }
}
