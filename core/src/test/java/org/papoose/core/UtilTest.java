// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.junit.Assert;
import org.junit.Test;
import org.osgi.framework.BundleException;
import org.papoose.core.descriptions.LazyActivationDescription;
import org.papoose.core.util.Util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** */
public class UtilTest {
    @Test
    public void testSetter() {
        MockPOJO pojo = new MockPOJO();

        Assert.assertTrue(Util.callSetter(pojo, "foo", "dogs"));
        Assert.assertEquals(pojo.getFoo(), "dogs");

        Assert.assertTrue(Util.callSetter(pojo, "how-now-brown-cow", "cats"));
        Assert.assertEquals(pojo.getHowNowBrownCow(), "cats");
    }

    @Test
    public void testMatch() {
        Assert.assertTrue(Util.match(":=", "foo:=bar", 3));
        Assert.assertFalse(Util.match(":=", "foo:bar", 3));
        Assert.assertFalse(Util.match(":=", "foo:", 3));
    }

    @Test
    public void testSplit() {
        String[] tokens = Util.split("foo:=bar", ":=");

        Assert.assertTrue(tokens.length == 2);
        Assert.assertEquals(tokens[0], "foo");
        Assert.assertEquals(tokens[1], "bar");

        tokens = Util.split("\"foo:=bar\":=bar", ":=");

        Assert.assertTrue(tokens.length == 2);
        Assert.assertEquals("\"foo:=bar\"", tokens[0]);
        Assert.assertEquals("bar", tokens[1]);
    }

    @Test
    public void testParseParameters() throws Exception {
        MockPOJO pojo = new MockPOJO();
        Map<String, Object> parameters = new HashMap<>();
        Set<String> paths = new HashSet<>();

        Util.parseParameters(
                "com.acme.dynamite;com.acme.gasoline;foo:=bar;foo=bar",
                pojo,
                parameters,
                true,
                paths);

        Assert.assertEquals(pojo.getFoo(), "bar");
        Assert.assertEquals(parameters.size(), 1);
        Assert.assertEquals(parameters.get("foo"), "bar");
        Assert.assertEquals(paths.size(), 2);
        Assert.assertTrue(paths.contains("com.acme.dynamite"));
        Assert.assertTrue(paths.contains("com.acme.gasoline"));

        parameters = new HashMap<>();
        paths = new HashSet<>();

        Util.parseParameters("com.acme.dynamite", pojo, parameters, true, paths);

        Assert.assertEquals(paths.size(), 1);
        Assert.assertTrue(paths.contains("com.acme.dynamite"));

        parameters = new HashMap<>();
        paths = new HashSet<>();
        pojo = new MockPOJO();

        Util.parseParameters("com.acme.dynamite;com.acme.gasoline", pojo, parameters, true, paths);

        Assert.assertEquals(pojo.getFoo(), null);
        Assert.assertEquals(parameters.size(), 0);
        Assert.assertEquals(paths.size(), 2);
        Assert.assertTrue(paths.contains("com.acme.dynamite"));
        Assert.assertTrue(paths.contains("com.acme.gasoline"));

        parameters = new HashMap<>();
        pojo = new MockPOJO();

        Util.parseParameters("foo:=\"bar;car;star\";foo=bar", pojo, parameters, true);

        Assert.assertEquals(pojo.getFoo(), "bar;car;star");
        Assert.assertEquals(parameters.size(), 1);
        Assert.assertEquals(parameters.get("foo"), "bar");

        parameters = new HashMap<>();
        pojo = new MockPOJO();

        Util.parseParameters("foo:=bar;foo=\"bar;car;star\"", pojo, parameters, true);

        Assert.assertEquals(pojo.getFoo(), "bar");
        Assert.assertEquals(parameters.size(), 1);
        Assert.assertEquals(parameters.get("foo"), "bar;car;star");

        parameters = new HashMap<>();
        pojo = new MockPOJO();

        Util.parseParameters(
                "foo:=bar;include:=\"Qux*,BarImpl,*Foo,*,*Baf*\";exclude:=QuxImpl",
                pojo,
                parameters,
                true);

        Assert.assertEquals("bar", pojo.getFoo());
        Assert.assertEquals(5, pojo.getInclude().size());
        Assert.assertEquals(1, pojo.getExclude().size());
        Assert.assertTrue(Util.match(pojo.getInclude().get(0), "QuxFoo"));
        Assert.assertTrue(Util.match(pojo.getInclude().get(1), "BarImpl"));
        Assert.assertTrue(Util.match(pojo.getInclude().get(2), "QuxFoo"));
        Assert.assertTrue(Util.match(pojo.getInclude().get(3), "ANYTHING"));
        Assert.assertTrue(Util.match(pojo.getInclude().get(4), "ANYBafTHING"));
        Assert.assertEquals("Qux*", Util.encodeName(pojo.getInclude().get(0)));
        Assert.assertEquals("BarImpl", Util.encodeName(pojo.getInclude().get(1)));
        Assert.assertEquals("*Foo", Util.encodeName(pojo.getInclude().get(2)));
        Assert.assertEquals("*", Util.encodeName(pojo.getInclude().get(3)));
        Assert.assertEquals("*Baf*", Util.encodeName(pojo.getInclude().get(4)));

        parameters = new HashMap<>();
        paths = new HashSet<>();
        pojo = new MockPOJO();

        Util.parseParameters("com.acme.*;com.*", pojo, parameters, true, paths);

        Assert.assertEquals(pojo.getFoo(), null);
        Assert.assertEquals(parameters.size(), 0);
        Assert.assertEquals(paths.size(), 2);
        Assert.assertTrue(paths.contains("com.acme."));
        Assert.assertTrue(paths.contains("com."));

        try {
            Util.parseParameters("**", pojo, parameters, true, paths);
            Assert.fail("Should have thrown a parse exception");
        } catch (BundleException ignore) {
        }

        try {
            Util.parseParameters("com.*.*", pojo, parameters, true, paths);
            Assert.fail("Should have thrown a parse exception");
        } catch (BundleException ignore) {
        }
    }

    @Test
    public void testParseLazyActivationDescription() throws Exception {
        LazyActivationDescription pojo = new LazyActivationDescription(true);

        Util.parseLazyActivationDescription(
                "include:=\"com.acme.service.base,com.acme.service.help\"", pojo);

        Assert.assertEquals(2, pojo.getInclude().size());
        Assert.assertTrue(pojo.getInclude().contains("com.acme.service.base"));
        Assert.assertTrue(pojo.getInclude().contains("com.acme.service.help"));

        pojo = new LazyActivationDescription(true);

        Util.parseLazyActivationDescription(
                "exclude:=\"com.acme.service.base,com.acme.service.help\"", pojo);

        Assert.assertEquals(2, pojo.getExclude().size());
        Assert.assertTrue(pojo.getExclude().contains("com.acme.service.base"));
        Assert.assertTrue(pojo.getExclude().contains("com.acme.service.help"));

        try {
            Util.parseLazyActivationDescription(
                    "include:=\"1com.acme.service.base,com.acme.service.help\"", pojo);
            Assert.fail("1com.acme.service.base is a bad path");
        } catch (BundleException ignore) {
        }

        try {
            Util.parseLazyActivationDescription(
                    "exclude:=\"1com.acme.service.base,com.acme.service.help\"", pojo);
            Assert.fail("1com.acme.service.base is a bad path");
        } catch (BundleException ignore) {
        }
    }

    @Test
    public void parseLazyActivationDescriptionIgnoresWhiteSpaceAroundPackageNames()
            throws Exception {
        Set<String> expected = new HashSet<>();
        expected.add("com.acme.service.base");
        expected.add("com.acme.service.help");

        LazyActivationDescription pojo = new LazyActivationDescription(true);

        Util.parseLazyActivationDescription(
                "include:=\"com.acme.service.base, com.acme.service.help\"", pojo);

        Assert.assertEquals(expected, pojo.getInclude());

        pojo = new LazyActivationDescription(true);

        Util.parseLazyActivationDescription(
                "exclude:=\"com.acme.service.base , com.acme.service.help\"", pojo);

        Assert.assertEquals(expected, pojo.getExclude());
    }

    @Test
    public void parseLazyActivationDescriptionReadsIncludeAndExclude() throws Exception {
        LazyActivationDescription pojo = new LazyActivationDescription(true);

        Util.parseLazyActivationDescription("include:=\"a.b\"; exclude:=\"c.d\"", pojo);

        Assert.assertEquals(Collections.singleton("a.b"), pojo.getInclude());
        Assert.assertEquals(Collections.singleton("c.d"), pojo.getExclude());
    }

    @Test
    public void testCombinations() {
        List<String> strings = new ArrayList<>();

        strings.add("a");
        strings.add("b");
        strings.add("c");
        strings.add("d");
        strings.add("e");
        strings.add("f");

        int count = 0;
        for (List<String> set : Util.combinations(strings)) {
            System.err.print("'");
            for (String s : set) {
                System.err.print(s);
            }
            System.err.println("'");
            count++;
        }
        Assert.assertTrue(count == 64);

        count = 0;
        for (List<String> set : Util.combinations(Collections.<String>emptyList())) {
            Assert.assertTrue(set.isEmpty());
            Assert.assertTrue(count++ == 0);
        }
    }

    private static class MockPOJO {
        private String foo;
        private String howNowBrownCow;
        private List<String[]> include = Collections.emptyList();
        private List<String[]> exclude = Collections.emptyList();

        public String getFoo() {
            return foo;
        }

        void setFoo(String foo) {
            this.foo = foo;
        }

        public String getHowNowBrownCow() {
            return howNowBrownCow;
        }

        void setHowNowBrownCow(String howNowBrownCow) {
            this.howNowBrownCow = howNowBrownCow;
        }

        public List<String[]> getInclude() {
            return include;
        }

        void setInclude(List<String[]> include) {
            this.include = include;
        }

        public List<String[]> getExclude() {
            return exclude;
        }

        void setExclude(List<String[]> exclude) {
            this.exclude = exclude;
        }
    }
}
