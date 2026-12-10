// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import java.util.Dictionary;
import java.util.Hashtable;

import org.junit.Assert;
import org.junit.Test;


/**
 *
 */
public class GreaterTest
{
    @Test
    public void test()
    {
        Dictionary<String, Object> dictionary = new Hashtable<String, Object>();
        Greater test = new Greater("foo", "45");

        dictionary.put("foo", 44L);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", 45L);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", 46L);
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("foo", 44);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", 45);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", 46);
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("foo", (short) 44);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", (short) 45);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", (short) 46);
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("foo", (byte) 44);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", (byte) 45);
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", (byte) 46);
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("foo", "bar");
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("foo", "44");
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", "45");
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", "46");
        Assert.assertFalse(test.match(dictionary));
    }
}
