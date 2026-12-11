// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.junit.Assert;
import org.junit.Test;
import org.osgi.framework.Filter;
import org.papoose.core.filter.Parser;

import java.util.Dictionary;
import java.util.Hashtable;

/** */
public class FilterImplTest {
    private final Parser parser = new Parser();

    @Test
    public void test() throws Exception {
        Dictionary<String, Object> dictionary = new Hashtable<>();
        dictionary.put("c and f", new String[] {"a", "b", "c"});
        Filter filter = new DefaultFilter(parser.parse("   ( c and f    =c) "));

        Assert.assertTrue(filter.matchCase(dictionary));
        Assert.assertEquals("(c and f=c)", filter.toString());

        dictionary.put("service.pid", "USB-1232312452");
        dictionary.put("vendor", "ibm");
        filter =
                new DefaultFilter(
                        parser.parse(
                                " ( & (service.pid=USB-1232312452)( | (vendor~=ericsson)( vendor "
                                        + " ~=ibm) ) ) "));
        Assert.assertEquals(
                "(&(service.pid=USB-1232312452)(|(vendor~=ericsson)(vendor~=ibm)))",
                filter.toString());

        Assert.assertTrue(filter.matchCase(dictionary));

        dictionary.put("vendor", "ericssin");
        filter =
                new DefaultFilter(
                        parser.parse(
                                " ( & (service.pid=USB-1232312452)( | (   vendor  "
                                        + " ~=ericsson)(vendor~=ibm) ) ) "));

        Assert.assertFalse(filter.matchCase(dictionary));

        dictionary.put("vendor", "ericssin01");
        filter =
                new DefaultFilter(
                        parser.parse(
                                " ( & (service.pid=USB-1232312452)( |"
                                    + " (vendor~=ericsson01)(vendor~=ibm) ) (!(vendor=ibm))) "));

        Assert.assertTrue(filter.matchCase(dictionary));

        dictionary.put("present", "oohrah");
        filter = new DefaultFilter(parser.parse(" ( present =*) "));

        Assert.assertTrue(filter.matchCase(dictionary));

        dictionary.put("substr", "How now brown cow");
        filter = new DefaultFilter(parser.parse(" ( substr =*no*brown*) "));

        Assert.assertTrue(filter.matchCase(dictionary));

        filter = new DefaultFilter(parser.parse(" ( substr =*now*) "));

        Assert.assertTrue(filter.matchCase(dictionary));

        filter = new DefaultFilter(parser.parse(" ( substr =H*no*brown*w) "));

        Assert.assertTrue(filter.matchCase(dictionary));

        filter = new DefaultFilter(parser.parse(" ( substr =How*) "));

        Assert.assertTrue(filter.matchCase(dictionary));

        filter = new DefaultFilter(parser.parse(" ( substr =*cow) "));

        Assert.assertTrue(filter.matchCase(dictionary));

        filter = new DefaultFilter(parser.parse(" ( substr =How*br*n cow) "));

        Assert.assertTrue(filter.matchCase(dictionary));

        dictionary.put("substr", "How now brown cow ");
        filter = new DefaultFilter(parser.parse(" ( substr =How*br*n cow ) "));

        Assert.assertTrue(filter.matchCase(dictionary));

        dictionary.put("substr", "How now* brown cow ");
        filter = new DefaultFilter(parser.parse(" ( substr =How*\\**br*n cow ) "));

        Assert.assertTrue(filter.matchCase(dictionary));

        dictionary.put("substr", "How now* brown (cow) ");
        filter = new DefaultFilter(parser.parse(" ( substr =How*\\**br*n \\(cow\\) ) "));

        Assert.assertTrue(filter.matchCase(dictionary));

        dictionary.remove("substr");
        dictionary.put("SuBsTr", "How now* brown (cow) ");

        Assert.assertFalse(filter.matchCase(dictionary));

        dictionary = new Hashtable<>();
        dictionary.put("SeRvIcE.pId", "USB-1232312452");
        dictionary.put("VeNdOr", "ericssin01");

        filter =
                new DefaultFilter(
                        parser.parse(
                                "(&(service.pid=USB-1232312452)(|(vendor~=ericssin01)(vendor~=ibm))(!(vendor=ibm)))"));

        Assert.assertTrue(filter.match(dictionary));
    }
}
