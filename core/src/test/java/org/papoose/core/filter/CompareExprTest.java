// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;

import java.security.Permission;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.concurrent.atomic.AtomicInteger;

/** */
public class CompareExprTest {
    @Test
    @SuppressWarnings("removal")
    public void matchMakesConstructorAccessibleOnce() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Equal test = new Equal("x", "4");
        dictionary.put("x", new TestValues.EqualsValue("4"));
        Assert.assertTrue(test.match(dictionary));

        AtomicInteger checks = new AtomicInteger();
        SecurityManager previous = System.getSecurityManager();
        Assume.assumeTrue(installSecurityManager(checks));

        try {
            Assert.assertTrue(test.match(dictionary));
        } finally {
            System.setSecurityManager(previous);
        }

        Assert.assertEquals(0, checks.get());
    }

    /**
     * Installs a security manager that counts the checks for {@code suppressAccessChecks}.
     *
     * @param checks the counter
     * @return {@code false} if the Java runtime does not let a program install a security manager
     */
    @SuppressWarnings("removal")
    private static boolean installSecurityManager(AtomicInteger checks) {
        SecurityManager counter =
                new SecurityManager() {
                    @Override
                    public void checkPermission(Permission permission) {
                        if ("suppressAccessChecks".equals(permission.getName())) {
                            checks.incrementAndGet();
                        }
                    }
                };
        try {
            System.setSecurityManager(counter);

            return true;
        } catch (UnsupportedOperationException e) {
            // The Java runtime does not let a program install a security manager.
            return false;
        }
    }
}
