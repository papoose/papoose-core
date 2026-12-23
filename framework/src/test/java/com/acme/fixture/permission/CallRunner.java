// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.permission;

import java.util.concurrent.Callable;
import java.util.function.Function;

/**
 * Runs a call with the permissions of the bundle that loads this class. A test bundle loads this
 * class, so the code of the test bundle is on the stack during the call.
 */
public class CallRunner implements Function<Callable<?>, Exception> {
    /**
     * Runs a call.
     *
     * @param call the call to run
     * @return the exception that the call throws, or {@code null} if the call succeeds
     */
    @Override
    public Exception apply(Callable<?> call) {
        try {
            call.call();

            return null;
        } catch (Exception e) {
            return e;
        }
    }
}
