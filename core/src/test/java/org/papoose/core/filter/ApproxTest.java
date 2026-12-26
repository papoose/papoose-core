// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.Dictionary;
import java.util.Hashtable;

/** */
public class ApproxTest {
    @Test
    public void matchReturnsFalseWhenValueCannotConvert() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Approx test = new Approx("x", "ab", new DefaultApproxAlgorithm());

        dictionary.put("x", 'A');
        Assert.assertFalse(test.match(dictionary));
    }

    @Test
    public void matchUsesEqualsForValueThatIsNotComparable() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Approx test = new Approx("x", "4", new DefaultApproxAlgorithm());

        dictionary.put("x", new TestValues.EqualsValue("4"));
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", new TestValues.EqualsValue("5"));
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("x", new TestValues.ComparableValue("4"));
        Assert.assertTrue(test.match(dictionary));
    }

    @Test
    public void matchSkipsNullElement() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Approx test = new Approx("x", "abc", new DefaultApproxAlgorithm());

        dictionary.put("x", new Object[] {null, "A B C"});
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", Arrays.asList(null, "A B C"));
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", new Object[] {null, "xyz"});
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("x", Arrays.asList(null, "xyz"));
        Assert.assertFalse(test.match(dictionary));
    }

    @Test
    public void matchUsesEqualsForValueThatIsNotComparableWithItsType() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Approx test = new Approx("x", "4", new DefaultApproxAlgorithm());

        dictionary.put("x", new TestValues.ComparableWithStringValue("4"));
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", new TestValues.ComparableWithStringValue("5"));
        Assert.assertFalse(test.match(dictionary));
    }
}
