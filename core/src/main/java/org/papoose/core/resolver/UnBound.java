// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import org.papoose.core.Generation;

/**
 *
 */
public class UnBound extends UnResolved
{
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
