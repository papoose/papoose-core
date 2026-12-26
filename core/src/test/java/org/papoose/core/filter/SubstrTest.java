// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.Hashtable;
import java.util.Map;
import java.util.TreeMap;

/** */
public class SubstrTest {
    @Test
    public void testMatch() {
        TestSubtr test = new TestSubtr("foo", new String[] {"", "no", "brown", ""});

        Assert.assertTrue(test.match("How now brown cow"));
        Assert.assertTrue(test.match("How nobrown cow"));
        Assert.assertTrue(test.match("nobrown"));
        Assert.assertFalse(test.match("nomatch"));

        test = new TestSubtr("foo", new String[] {"", "brown", ""});

        Assert.assertTrue(test.match("How now brown cow"));
        Assert.assertTrue(test.match("How nobrown cow"));
        Assert.assertTrue(test.match("nobrown"));
        Assert.assertFalse(test.match("nomatch"));

        test = new TestSubtr("foo", new String[] {"H", "no", "brown", "w"});

        Assert.assertTrue(test.match("How now brown cow"));
        Assert.assertTrue(test.match("How nobrown cow"));
        Assert.assertTrue(test.match("Hnobrownw"));
        Assert.assertFalse(test.match("Hnomatchw"));

        test = new TestSubtr("foo", new String[] {"How", ""});

        Assert.assertTrue(test.match("How now brown cow"));
        Assert.assertTrue(test.match("How"));
        Assert.assertFalse(test.match("Hnomatchw"));

        test = new TestSubtr("foo", new String[] {"", "cow"});

        Assert.assertTrue(test.match("How now brown cow"));
        Assert.assertTrue(test.match("cow"));
        Assert.assertFalse(test.match("Hnomatchw"));
    }

    @Test
    public void testDictionary() {
        TestSubtr test = new TestSubtr("FoO", new String[] {"", "no", "brown", ""});
        Dictionary<String, Object> dictionary =
                new Dictionary<String, Object>() {
                    final Map<String, Object> map = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

                    public int size() {
                        return map.size();
                    }

                    public boolean isEmpty() {
                        return map.isEmpty();
                    }

                    public Enumeration<String> keys() {
                        return Collections.enumeration(map.keySet());
                    }

                    public Enumeration<Object> elements() {
                        return Collections.enumeration(map.values());
                    }

                    public Object get(Object key) {
                        return map.get(key);
                    }

                    public Object put(String key, Object value) {
                        return map.put(key, value);
                    }

                    public Object remove(Object key) {
                        return map.remove(key);
                    }
                };

        dictionary.put("FOO", "How now brown cow");
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("FOO", "How nobrown cow");
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("FOO", "nobrown");
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("FOO", new Object[] {null, false, 5.0, "nobrown"});
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("FOO", new String[] {null, "false", "5.0", "nobrown"});
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("FOO", "nomatch");
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("FOO", 5.0);
        Assert.assertFalse(test.match(dictionary));

        dictionary.remove("FOO");
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("FOO", new Object[] {null, false, 5.0, "nomatch"});
        Assert.assertFalse(test.match(dictionary));
    }

    @Test
    public void testDictionaryCase() {
        TestSubtr test = new TestSubtr("FoO", new String[] {"", "no", "brown", ""});
        Dictionary<String, Object> dictionary = new Hashtable<>();

        dictionary.put("FoO", "How now brown cow");
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("FoO", "How nobrown cow");
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("FoO", "nobrown");
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("FoO", new Object[] {null, false, 5.0, "nobrown"});
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("FoO", new String[] {null, "false", "5.0", "nobrown"});
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("FoO", "nomatch");
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("FoO", 5.0);
        Assert.assertFalse(test.match(dictionary));

        dictionary.remove("FoO");
        Assert.assertFalse(test.match(dictionary));

        dictionary.put("FoO", new Object[] {null, false, 5.0, "nomatch"});
        Assert.assertFalse(test.match(dictionary));
    }

    @Test
    public void matchSkipsNonStringElementsOfCollection() {
        TestSubtr test = new TestSubtr("foo", new String[] {"", "no", "brown", ""});
        Dictionary<String, Object> dictionary = new Hashtable<>();

        dictionary.put("foo", Arrays.asList(5, "nobrown"));
        Assert.assertTrue(test.match(dictionary));

        dictionary.put("foo", Arrays.asList(5, "nomatch"));
        Assert.assertFalse(test.match(dictionary));
    }

    @Test
    public void matchSkipsNullElementsOfCollection() {
        TestSubtr test = new TestSubtr("foo", new String[] {"", "no", "brown", ""});
        Dictionary<String, Object> dictionary = new Hashtable<>();

        dictionary.put("foo", Arrays.asList(null, "nobrown"));
        Assert.assertTrue(test.match(dictionary));
    }

    static class TestSubtr extends Substr {
        public TestSubtr(String attribute, String[] values) {
            super(attribute, values);
        }

        protected boolean match(String foo) {
            return super.match(foo);
        }
    }
}
