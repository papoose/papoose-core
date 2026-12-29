// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.Dictionary;
import java.util.Hashtable;

/** */
public class LesserTest {
    @Test
    public void matchComparesInLessOrEqualDirection() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Lesser test = new Lesser("foo", "45");

        dictionary.put("foo", 44L);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", 45L);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", 46L);
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("foo", "44");
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", "45");
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", "46");
        Assert.assertFalse(test.match(dictionary));

        Lesser comparable = new Lesser("x", "42");

        dictionary.put("x", new TestValues.ComparableValue("42"));
        Assert.assertTrue(comparable.match(dictionary));

        dictionary.put("x", new TestValues.ComparableValue("43"));
        Assert.assertFalse(comparable.match(dictionary));
    }

    @Test
    public void matchUsesEqualsForValueThatIsNotComparable() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Lesser test = new Lesser("x", "4");

        dictionary.put("x", new TestValues.EqualsValue("4"));
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", new TestValues.EqualsValue("5"));
        Assert.assertFalse(test.match(dictionary));
    }

    @Test
    public void toStringUsesLessOrEqualOperator() {
        Assert.assertEquals("(a<=5)", new Lesser("a", "5").toString());
    }

    @Test
    public void matchSkipsNullElement() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Lesser test = new Lesser("x", "45");

        dictionary.put("x", new Object[] {null, 44});
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", Arrays.asList(null, 44));
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", new Object[] {null, 46});
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("x", Arrays.asList(null, 46));
        Assert.assertFalse(test.match(dictionary));
    }

    @Test
    public void matchUsesEqualsForValueThatIsNotComparableWithItsType() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Lesser test = new Lesser("x", "4");

        dictionary.put("x", new TestValues.ComparableWithStringValue("4"));
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("x", new TestValues.ComparableWithStringValue("5"));
        Assert.assertFalse(test.match(dictionary));
    }

    @Test
    public void matchUsesEqualityForBoolean() {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        Lesser isFalse = new Lesser("flag", "false");
        Lesser isTrue = new Lesser("flag", "true");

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
