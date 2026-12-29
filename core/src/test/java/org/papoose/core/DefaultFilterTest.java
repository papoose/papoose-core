// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.junit.Assert;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.Filter;
import org.osgi.framework.ServiceReference;
import org.papoose.core.filter.Expr;
import org.papoose.core.filter.Parser;

import java.util.Dictionary;
import java.util.Hashtable;

/** */
public class DefaultFilterTest {
    private final Parser parser = new Parser();

    @Test
    public void filtersWithSameNormalizedStringAreEqual() throws Exception {
        Filter first = createFilter("( a = bedroom  )");
        Filter second = createFilter(" (a= bedroom  ) ");

        Assert.assertEquals("(a= bedroom  )", first.toString());
        Assert.assertEquals("(a= bedroom  )", second.toString());
        Assert.assertEquals(first, second);
        Assert.assertEquals(second, first);
        Assert.assertEquals(first.hashCode(), second.hashCode());
    }

    @Test
    public void matchIgnoresKeysThatAreNotStrings() throws Exception {
        Filter filter = createFilter("(5=x)");
        Dictionary<Object, Object> dictionary = new Hashtable<>();
        dictionary.put(5, "x");

        Assert.assertFalse(filter.match(dictionary));
    }

    @Test
    public void matchRejectsKeysThatDifferOnlyInCase() throws Exception {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        dictionary.put("a", "1");
        dictionary.put("A", "1");

        assertMatchRejects("(a=1)", dictionary);
        assertMatchRejects("(b=1)", dictionary);
    }

    @Test
    public void matchCaseAcceptsKeysThatDifferOnlyInCase() throws Exception {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        dictionary.put("a", "1");
        dictionary.put("A", "2");

        Assert.assertTrue(createFilter("(a=1)").matchCase(dictionary));
        Assert.assertFalse(createFilter("(a=2)").matchCase(dictionary));
    }

    @Test
    public void matchReturnsFalseForNullDictionary() throws Exception {
        Filter filter = createFilter("(room=bedroom)");

        Assert.assertFalse(filter.match((Dictionary) null));
    }

    @Test
    public void matchConstructsTargetOfNonPublicClass() throws Exception {
        Filter filter = createFilter("(x=42)");
        Dictionary<String, Object> dictionary = new Hashtable<>();
        dictionary.put("x", new HiddenValue("42"));

        Assert.assertTrue(filter.match(dictionary));
    }

    @Test
    public void matchAcceptsServiceReferenceOfOtherImplementation() throws Exception {
        ServiceReference reference = new RoomReference();

        Assert.assertTrue(createFilter("(room=bedroom)").match(reference));
        Assert.assertFalse(createFilter("(room=abc)").match(reference));
    }

    private void assertMatchRejects(String filterString, Dictionary<String, Object> dictionary)
            throws Exception {
        Filter filter = createFilter(filterString);

        try {
            filter.match(dictionary);
        } catch (IllegalArgumentException e) {
            return;
        }

        Assert.fail("The filter did not throw IllegalArgumentException");
    }

    private Filter createFilter(String filter) throws Exception {
        Expr expr = parser.parse(filter);

        return new DefaultFilter(expr);
    }

    /** A value class that is not public, in a package that is not the package of the parser. */
    static final class HiddenValue {
        private final String value;

        public HiddenValue(String value) {
            this.value = value;
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof HiddenValue && value.equals(((HiddenValue) obj).value);
        }

        @Override
        public int hashCode() {
            return value.hashCode();
        }
    }

    /** A service reference that is not a framework reference and has one property. */
    static final class RoomReference implements ServiceReference {
        @Override
        public Object getProperty(String key) {
            return "Room".equals(key) ? "bedroom" : null;
        }

        @Override
        public String[] getPropertyKeys() {
            return new String[] {"Room"};
        }

        @Override
        public Bundle getBundle() {
            return null;
        }

        @Override
        public Bundle[] getUsingBundles() {
            return null;
        }

        @Override
        public boolean isAssignableTo(Bundle bundle, String className) {
            return false;
        }

        @Override
        public int compareTo(Object reference) {
            return 0;
        }
    }
}
