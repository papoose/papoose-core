// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import static org.junit.Assert.assertNotSame;
import static org.junit.Assume.assumeTrue;

import org.junit.Test;

import java.security.AccessControlContext;
import java.security.AccessController;
import java.security.DomainCombiner;

/** Tests {@link SecurityUtils}. */
public class SecurityUtilsTest {
    @Test
    public void doPrivilegedExceptionActionRunsActionDirectlyWithoutSecurityManager()
            throws Exception {
        assumeTrue("a security manager is installed", System.getSecurityManager() == null);

        DomainCombiner combiner = (current, assigned) -> current;
        AccessControlContext callerContext = AccessController.getContext();
        AccessControlContext context = new AccessControlContext(callerContext, combiner);

        DomainCombiner seen =
                SecurityUtils.doPrivilegedExceptionAction(
                        () -> AccessController.getContext().getDomainCombiner(), context);

        assertNotSame(combiner, seen);
    }
}
