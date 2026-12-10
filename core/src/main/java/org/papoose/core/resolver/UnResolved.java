// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import org.papoose.core.Generation;

/**
 * A candidate for an unresolved generation.
 * Subclasses must implement {@link #clone()}.
 */
public abstract class UnResolved extends Candidate implements Cloneable
{
    /**
     * Creates a candidate for an unresolved generation.
     *
     * @param toBeResolved the generation to resolve
     */
    protected UnResolved(Generation toBeResolved)
    {
        super(toBeResolved);
    }

    /**
     * Returns the generation to resolve.
     * This method returns the same generation as {@link #getGeneration()}.
     *
     * @return the generation to resolve
     */
    public Generation getToBeResolved()
    {
        return getGeneration();
    }

    @Override
    public abstract Object clone() throws CloneNotSupportedException;
}
