// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import org.papoose.core.Generation;
import org.papoose.core.util.ToStringCreator;

/**
 * Base wrapper for bundle generations as the resolver searches for a compatible solution in the
 * bundle space. Extensions of this class will contain the necessary intermediate data to assist in
 * this search and will contain the information needed to assemble resolved bundles and their class
 * loaders if a consistent solution set is found.
 */
public class Candidate {
    /**
     * The generation that is to be used to identify this instance of candidate. This could either
     * be a resolved host, a host bound to its fragments that needs to be resolved, or a bundle or a
     * bundle fragment that is unresolved but not yet bound.
     */
    private final Generation generation;

    /**
     * Creates a candidate for a generation.
     *
     * @param generation the generation that identifies this candidate
     */
    public Candidate(Generation generation) {
        assert generation != null;

        this.generation = generation;
    }

    /**
     * TODO: Not sure if code should have access to this
     *
     * @return the generation that is to be used to identify this instance
     */
    public Generation getGeneration() {
        return generation;
    }

    /**
     * All candidates refer to a specific bundle generation and so no two candidates are equal
     * unless the bundle that they wrap are equal.
     *
     * @param obj the reference object with which to compare.
     * @return <code>true</code> if this object is the same as the obj argument; <code>false</code>
     *     otherwise.
     */
    @Override
    public final boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Candidate)) {
            return false;
        }

        Candidate candidate = (Candidate) obj;

        return generation.equals(candidate.generation);
    }

    /**
     * All candidates refer to a specific bundle generation and so no two candidates are equal
     * unless the bundle that they wrap are equal. Therefore we override the <code>hashCode()</code>
     * method to accomplish these special semantics.
     *
     * @return a hash code value for this object.
     */
    @Override
    public final int hashCode() {
        return generation.hashCode();
    }

    @Override
    public String toString() {
        ToStringCreator creator = new ToStringCreator(this);

        creator.append("symbolicName", getGeneration().getSymbolicName());
        creator.append("version", getGeneration().getVersion());
        creator.append("generation", getGeneration().getGeneration());

        return creator.toString();
    }
}
