// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import org.papoose.core.Generation;

/**
 *
 */
public abstract class UnResolved extends Candidate implements Cloneable
{
    protected UnResolved(Generation toBeResolved)
    {
        super(toBeResolved);
    }

    public Generation getToBeResolved()
    {
        return getGeneration();
    }

    @Override
    public abstract Object clone() throws CloneNotSupportedException;
}
