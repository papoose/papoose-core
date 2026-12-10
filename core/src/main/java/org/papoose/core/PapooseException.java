// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

/**
 * A checked exception that reports a failure of a Papoose framework operation.
 */
public class PapooseException extends Exception
{
    /**
     * Creates an exception with no detail message and no cause.
     */
    public PapooseException()
    {
    }

    /**
     * Creates an exception with a detail message.
     *
     * @param message the detail message
     */
    public PapooseException(String message)
    {
        super(message);
    }

    /**
     * Creates an exception with a detail message and a cause.
     *
     * @param message the detail message
     * @param cause   the cause of this exception
     */
    public PapooseException(String message, Throwable cause)
    {
        super(message, cause);
    }

    /**
     * Creates an exception with a cause.
     *
     * @param cause the cause of this exception
     */
    public PapooseException(Throwable cause)
    {
        super(cause);
    }
}
