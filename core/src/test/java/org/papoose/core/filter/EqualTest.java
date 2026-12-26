// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import org.junit.Assert;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Dictionary;
import java.util.Hashtable;

/** */
public class EqualTest {
    @Test
    public void matchContinuesAfterElementThatCannotConvert() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Equal test = new Equal("x", "abc");

        dictionary.put("x", new Object[] {34, "abc"});
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", Arrays.asList(34L, "abc"));
        Assert.assertTrue(test.match(dictionary));
    }

    @Test
    public void matchUsesCompareToForComparable() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Equal test = new Equal("x", "42");

        dictionary.put("x", new TestValues.ComparableValue("42"));
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", new TestValues.ComparableValue("43"));
        Assert.assertFalse(test.match(dictionary));
    }

    @Test
    public void matchComparesBigDecimalWithCompareTo() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Equal test = new Equal("x", "4.10");

        dictionary.put("x", new BigDecimal("4.1"));
        Assert.assertTrue(test.match(dictionary));
    }

    @Test
    public void matchSkipsNullElement() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Equal test = new Equal("x", "abc");

        dictionary.put("x", new Object[] {null, "abc"});
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", Arrays.asList(null, "abc"));
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", new Object[] {null, "xyz"});
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("x", Arrays.asList(null, "xyz"));
        Assert.assertFalse(test.match(dictionary));
    }

    @Test
    public void matchUsesEqualsForValueThatIsNotComparableWithItsType() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Equal test = new Equal("x", "4");

        dictionary.put("x", new TestValues.ComparableWithStringValue("4"));
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", new TestValues.ComparableWithStringValue("5"));
        Assert.assertFalse(test.match(dictionary));
    }
}
