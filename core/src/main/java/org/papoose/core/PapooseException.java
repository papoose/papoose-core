// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

/**
 *
 */
public class PapooseException extends Exception
{
    public PapooseException()
    {
    }

    public PapooseException(String message)
    {
        super(message);
    }

    public PapooseException(String message, Throwable cause)
    {
        super(message, cause);
    }

    public PapooseException(Throwable cause)
    {
        super(cause);
    }
}
