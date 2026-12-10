// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

/**
 * Asserts are a good thing.  The only occasional problem is that if asserts
 * are not enabled then the conditional is not executed.  This forces the
 * awkward use of temporary booleans.  This utility class allows for the
 * unconditional execution of conditionals.
 * <p/>
 * Modern day JVMs will eventually inline these calls and so there should be no
 * performance issues with this code.
 */
public final class Assert
{
    public static void assertTrue(boolean test)
    {
        assert test;
    }

    public static void assertTrue(boolean test, String message)
    {
        assert test : message;
    }

    private Assert() { }
}
