// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import org.junit.Assert;
import org.junit.Test;

/** */
public class DefaultApproxAlgorithmTest {
    private final DefaultApproxAlgorithm algorithm = new DefaultApproxAlgorithm();

    @Test
    public void testIgnoresWhitespaceInStrings() {
        Assert.assertTrue(algorithm.test("bedroom", " B E D R O O M "));
        Assert.assertTrue(algorithm.test("Service A", "servicea"));
        Assert.assertFalse(algorithm.test("bedroom", "kitchen"));
    }

    @Test
    public void testIgnoresCaseOfCharacters() {
        Assert.assertTrue(algorithm.test('A', 'a'));
        Assert.assertTrue(algorithm.test('d', 'D'));
    }
}
