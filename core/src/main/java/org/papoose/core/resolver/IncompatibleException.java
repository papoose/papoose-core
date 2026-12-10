// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

/**
 * Thrown if the imports and/or exports of a host and its fragments are
 * incompatible.
 */
public class IncompatibleException extends Exception
{
    public IncompatibleException()
    {
    }

    public IncompatibleException(String message)
    {
        super(message);
    }

    public IncompatibleException(String message, Throwable cause)
    {
        super(message, cause);
    }

    public IncompatibleException(Throwable cause)
    {
        super(cause);
    }
}
