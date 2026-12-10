// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

/**
 *
 */
public class FatalError extends Error
{
    public FatalError()
    {
    }

    public FatalError(String message)
    {
        super(message);
    }

    public FatalError(String message, Throwable cause)
    {
        super(message, cause);
    }

    public FatalError(Throwable cause)
    {
        super(cause);
    }
}
