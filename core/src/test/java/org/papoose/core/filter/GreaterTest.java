// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import org.junit.Assert;
import org.junit.Test;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.Dictionary;
import java.util.Hashtable;

/** */
public class GreaterTest {
    @Test
    public void test() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Greater test = new Greater("foo", "45");

        dictionary.put("foo", 44L);
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("foo", 45L);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", 46L);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", 44);
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("foo", 45);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", 46);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", (short) 44);
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("foo", (short) 45);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", (short) 46);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", (byte) 44);
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("foo", (byte) 45);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", (byte) 46);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", "bar");
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", "44");
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("foo", "45");
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", "46");
        Assert.assertTrue(test.match(dictionary));
    }

    @Test
    public void matchReturnsFalseWhenValueCannotConvert() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Greater test = new Greater("x", "abc");

        dictionary.put("x", BigInteger.ONE);
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("x", 'A');
        Assert.assertFalse(test.match(dictionary));
    }

    @Test
    public void matchUsesEqualsForValueThatIsNotComparable() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Greater test = new Greater("x", "4");

        dictionary.put("x", new TestValues.EqualsValue("4"));
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", new TestValues.EqualsValue("5"));
        Assert.assertFalse(test.match(dictionary));
    }

    @Test
    public void matchSkipsNullElement() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Greater test = new Greater("x", "45");

        dictionary.put("x", new Object[] {null, 46});
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", Arrays.asList(null, 46));
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", new Object[] {null, 44});
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("x", Arrays.asList(null, 44));
        Assert.assertFalse(test.match(dictionary));
    }

    @Test
    public void matchUsesEqualsForValueThatIsNotComparableWithItsType() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Greater test = new Greater("x", "4");

        dictionary.put("x", new TestValues.ComparableWithStringValue("4"));
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", new TestValues.ComparableWithStringValue("5"));
        Assert.assertFalse(test.match(dictionary));
    }

    @Test
    public void matchUsesEqualityForBoolean() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Greater isFalse = new Greater("flag", "false");
        Greater isTrue = new Greater("flag", "true");

        dictionary.put("flag", true);
        Assert.assertFalse(isFalse.match(dictionary));
        Assert.assertTrue(isTrue.match(dictionary));

        dictionary.put("flag", false);
        Assert.assertTrue(isFalse.match(dictionary));
        Assert.assertFalse(isTrue.match(dictionary));

        dictionary.put("flag", new boolean[] {true});
        Assert.assertFalse(isFalse.match(dictionary));
        Assert.assertTrue(isTrue.match(dictionary));

        dictionary.put("flag", Arrays.asList(false));
        Assert.assertTrue(isFalse.match(dictionary));
        Assert.assertFalse(isTrue.match(dictionary));
    }
}
