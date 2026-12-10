// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import org.papoose.core.Generation;

/**
 * A candidate for a generation that is unresolved and not bound to
 * fragments.
 */
public class UnBound extends UnResolved
{
    /**
     * Creates an unbound candidate for a generation.
     *
     * @param toBeResolved the generation to resolve
     */
    public UnBound(Generation toBeResolved)
    {
        super(toBeResolved);
    }

    @SuppressWarnings({ "CloneDoesntCallSuperClone" })
    public Object clone() throws CloneNotSupportedException
    {
        return new UnBound(getToBeResolved());
    }
}
