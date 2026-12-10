// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

/**
 * An error that reports a fatal failure in the framework.
 */
public class FatalError extends Error
{
    /**
     * Creates a fatal error with no message and no cause.
     */
    public FatalError()
    {
    }

    /**
     * Creates a fatal error with the given message.
     *
     * @param message the detail message
     */
    public FatalError(String message)
    {
        super(message);
    }

    /**
     * Creates a fatal error with the given message and cause.
     *
     * @param message the detail message
     * @param cause the cause of the error
     */
    public FatalError(String message, Throwable cause)
    {
        super(message, cause);
    }

    /**
     * Creates a fatal error with the given cause.
     *
     * @param cause the cause of the error
     */
    public FatalError(Throwable cause)
    {
        super(cause);
    }
}
