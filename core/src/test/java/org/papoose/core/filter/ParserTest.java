// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import org.junit.Assert;
import org.junit.Test;
import org.osgi.framework.InvalidSyntaxException;

import java.util.Collections;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.Hashtable;
import java.util.Map;
import java.util.TreeMap;

/** */
public class ParserTest {
    private final Parser parser = new Parser();

    @Test
    public void test() throws Exception {
        try {
            parser.parse(
                    " ( & (service.pid=USB-1232312452)( | (vendor~=ericsson)( vendor  ~ibm) ) ) ");
            Assert.fail("Should have thrown an exception");
        } catch (InvalidSyntaxException doNothing) {
        }

        Dictionary<String, Object> dictionary = new Hashtable<>();
        dictionary.put("c and f", new String[] {"a", "b", "c"});
        Expr filter = parser.parse("   ( c and f    =c) ");

        Assert.assertTrue(filter.match(dictionary));

        dictionary.put("service.pid", "USB-1232312452");
        dictionary.put("vendor", "ibm");
        filter =
                parser.parse(
                        " ( & (service.pid=USB-1232312452)( | (vendor~=ericsson)( vendor  ~=ibm) )"
                                + " ) ");

        Assert.assertTrue(filter.match(dictionary));

        dictionary.put("vendor", "ericssin");
        filter =
                parser.parse(
                        " ( & (service.pid=USB-1232312452)( | (   vendor   ~=ericsson)(vendor~=ibm)"
                                + " ) ) ");

        Assert.assertFalse(filter.match(dictionary));

        dictionary.put("vendor", "ericssin01");
        filter =
                parser.parse(
                        " ( & (service.pid=USB-1232312452)( | (vendor~=ericsson01)(vendor~=ibm) )"
                                + " (!(vendor=ibm))) ");

        Assert.assertTrue(filter.match(dictionary));

        dictionary.put("present", "oohrah");
        filter = parser.parse(" ( present =*) ");

        Assert.assertTrue(filter.match(dictionary));

        dictionary.put("substr", "How now brown cow");
        filter = parser.parse(" ( substr =*no*brown*) ");

        Assert.assertTrue(filter.match(dictionary));

        filter = parser.parse(" ( substr =*now*) ");

        Assert.assertTrue(filter.match(dictionary));

        filter = parser.parse(" ( substr =*own*) ");

        Assert.assertTrue(filter.match(dictionary));

        filter = parser.parse(" ( substr =*own*o*) ");

        Assert.assertTrue(filter.match(dictionary));

        filter = parser.parse(" ( substr =H*no*brown*w) ");

        Assert.assertTrue(filter.match(dictionary));

        filter = parser.parse(" ( substr =How*) ");

        Assert.assertTrue(filter.match(dictionary));

        filter = parser.parse(" ( substr =*cow) ");

        Assert.assertTrue(filter.match(dictionary));

        filter = parser.parse(" ( substr =How*br*n cow) ");

        Assert.assertTrue(filter.match(dictionary));

        dictionary.put("substr", "How now brown cow ");
        filter = parser.parse(" ( substr =How*br*n cow ) ");

        Assert.assertTrue(filter.match(dictionary));

        dictionary.put("substr", "How now* brown cow ");
        filter = parser.parse(" ( substr =How*\\**br*n cow ) ");

        Assert.assertTrue(filter.match(dictionary));

        dictionary.put("substr", "How now* brown (cow) ");
        filter = parser.parse(" ( substr =How*\\**br*n \\(cow\\) ) ");

        Assert.assertTrue(filter.match(dictionary));

        dictionary.remove("substr");
        dictionary.put("SuBsTr", "How now* brown (cow) ");

        Assert.assertFalse(filter.match(dictionary));

        dictionary =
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

        dictionary.put("SeRvIcE.pId", "USB-1232312452");
        dictionary.put("VeNdOr", "ericssin01");

        filter =
                parser.parse(
                        "(&(service.pid=USB-1232312452)(|(vendor~=ericssin01)(vendor~=ibm))(!(vendor=ibm)))");

        Assert.assertTrue(filter.match(dictionary));

        long start = System.currentTimeMillis();
        final int COUNT1 = 500000;

        for (int i = 0; i < COUNT1; i++) {
            parser.parse(
                    "(&(service.pid=USB-1232312452)(|(vendor~=ericssin01)(vendor~=ibm))(!(vendor=ibm)))");
        }

        long stop = System.currentTimeMillis();

        System.err.println("time: " + (stop - start) * 1000.0 / COUNT1 + "ns");

        start = System.currentTimeMillis();
        final int COUNT2 = 500000;

        dictionary.put("vendor", "ericssin01");
        filter =
                parser.parse(
                        "(&(service.pid=USB-1232312452)(|(vendor~=ericssin01)(vendor~=ibm))(!(vendor=ibm)))");
        for (int i = 0; i < COUNT2; i++) {
            filter.match(dictionary);
        }

        stop = System.currentTimeMillis();

        System.err.println("time case sensitive: " + (stop - start) * 1000.0 / COUNT2 + "ns");

        start = System.currentTimeMillis();
        final int COUNT3 = 500000;

        filter =
                parser.parse(
                        "(&(service.pid=USB-1232312452)(|(vendor~=ericssin01)(vendor~=ibm))(!(vendor=ibm)))");
        for (int i = 0; i < COUNT2; i++) {
            dictionary =
                    new Dictionary<String, Object>() {
                        final Map<String, Object> map =
                                new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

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

            dictionary.put("SeRvIcE.pId", "USB-1232312452");
            dictionary.put("VeNdOr", "ericssin01");

            filter.match(dictionary);
        }

        stop = System.currentTimeMillis();

        System.err.println("time case insensitive " + (stop - start) * 1000.0 / COUNT3 + "ns");
    }

    @Test
    public void parseRejectsParenthesisInAttribute() {
        assertInvalid("(a)b=c)");
        assertInvalid("(a(b=c)");
    }

    @Test
    public void parseRejectsOperationWithoutOperator() {
        assertInvalid("(345)");
        assertInvalid("(&(a=b)(345))");
    }

    @Test
    public void parseRejectsCharactersAfterFilter() {
        assertInvalid("(abc = ))");
        assertInvalid("  (room = b**oo!*m*) ) ");
    }

    @Test
    public void parseIgnoresWhitespaceAroundAttribute() throws Exception {
        Expr filter = parser.parse("(\u2003a\u2003=b)");
        Dictionary<String, Object> dictionary = new Hashtable<>();
        dictionary.put("a", "b");

        Assert.assertEquals("(a=b)", filter.toString());
        Assert.assertTrue(filter.match(dictionary));
    }

    @Test
    public void toStringEscapesSpecialCharactersInValue() throws Exception {
        String[] filters = {
            "(a=true\\(x\\))", "(a~=\\*b)", "(a>=x\\\\y)", "(a<=\\)z)", "(a=\\(o*\\\\\\)\\*)"
        };

        for (String filter : filters) {
            String normalized = parser.parse(filter).toString();
            String reparsed = parser.parse(normalized).toString();

            Assert.assertEquals(filter, normalized);
            Assert.assertEquals(filter, reparsed);
        }
    }

    private void assertInvalid(String filter) {
        try {
            parser.parse(filter);
            Assert.fail("Expected InvalidSyntaxException for " + filter);
        } catch (InvalidSyntaxException expected) {
            // The filter string is not valid.
        }
    }
}
