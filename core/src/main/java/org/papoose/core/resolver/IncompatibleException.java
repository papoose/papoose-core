// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

/**
 * Thrown if the imports and/or exports of a host and its fragments are
 * incompatible.
 */
public class IncompatibleException extends Exception
{
    /**
     * Creates an exception with no detail message.
     */
    public IncompatibleException()
    {
    }

    /**
     * Creates an exception with a detail message.
     *
     * @param message the detail message
     */
    public IncompatibleException(String message)
    {
        super(message);
    }

    /**
     * Creates an exception with a detail message and a cause.
     *
     * @param message the detail message
     * @param cause the cause of this exception
     */
    public IncompatibleException(String message, Throwable cause)
    {
        super(message, cause);
    }

    /**
     * Creates an exception with a cause.
     *
     * @param cause the cause of this exception
     */
    public IncompatibleException(Throwable cause)
    {
        super(cause);
    }
}
