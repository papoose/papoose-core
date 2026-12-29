// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;
import org.papoose.core.L18nResourceBundle;
import org.papoose.core.spi.ArchiveStore;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Tests the locale parser and the resource bundle search of {@link I18nUtils}. */
public class I18nUtilsTest {
    @Test
    public void parseLocaleKeepsVariant() {
        Locale locale = I18nUtils.parseLocale("en_GB_welsh");

        assertEquals(new Locale("en", "GB", "welsh"), locale);
    }

    @Test
    public void parseLocaleKeepsUnderscoresInVariant() {
        Locale locale = I18nUtils.parseLocale("es_ES_Traditional_WIN");

        assertEquals("es", locale.getLanguage());
        assertEquals("ES", locale.getCountry());
        assertEquals("Traditional_WIN", locale.getVariant());
    }

    @Test
    public void loadResourceBundleReturnsParentWhenNoStoreHasTheEntry() throws IOException {
        List<String> requests = new ArrayList<>();
        ArchiveStore first = store("first", null, requests);
        ArchiveStore second = store("second", null, requests);
        L18nResourceBundle parent = bundle("key=parent");

        L18nResourceBundle result =
                I18nUtils.loadResourceBundle(
                        Arrays.asList(first, second), "base", parent, Locale.FRENCH);

        assertSame(parent, result);
        assertEquals(Arrays.asList("first base fr", "second base fr"), requests);
    }

    @Test
    public void loadResourceBundleReturnsBundleOfFirstStoreThatHasTheEntry() throws IOException {
        List<String> requests = new ArrayList<>();
        L18nResourceBundle found = bundle("key=found");
        ArchiveStore first = store("first", null, requests);
        ArchiveStore second = store("second", found, requests);
        ArchiveStore third = store("third", bundle("key=third"), requests);
        L18nResourceBundle parent = bundle("other=parent");

        L18nResourceBundle result =
                I18nUtils.loadResourceBundle(
                        Arrays.asList(first, second, third), "base", parent, null);

        assertSame(found, result);
        assertEquals("parent", result.getString("other"));
        assertEquals(Arrays.asList("first base null", "second base null"), requests);
    }

    @Test
    public void loadResourceBundleSkipsStoreThatThrowsIllegalArgumentException() {
        L18nResourceBundle parent = null;
        ArchiveStore store =
                (ArchiveStore)
                        Proxy.newProxyInstance(
                                ArchiveStore.class.getClassLoader(),
                                new Class<?>[] {ArchiveStore.class},
                                (proxy, method, args) -> {
                                    if ("getResourceBundle".equals(method.getName())
                                            && args.length == 2) {
                                        throw new IllegalArgumentException("Malformed escape");
                                    }
                                    throw new AssertionError("Unexpected call: " + method);
                                });

        L18nResourceBundle result =
                I18nUtils.loadResourceBundle(
                        Collections.singletonList(store), "base", parent, Locale.FRENCH);

        assertSame(parent, result);
    }

    /**
     * Creates an archive store that records each localization request as {@code "name baseName
     * locale"}. The store fails the test if the caller reads an entry stream.
     */
    private static ArchiveStore store(String name, L18nResourceBundle bundle, List<String> log) {
        return (ArchiveStore)
                Proxy.newProxyInstance(
                        ArchiveStore.class.getClassLoader(),
                        new Class<?>[] {ArchiveStore.class},
                        (proxy, method, args) -> {
                            if ("getResourceBundle".equals(method.getName()) && args.length == 2) {
                                log.add(name + " " + args[0] + " " + args[1]);
                                return bundle;
                            }
                            throw new AssertionError("Unexpected call: " + method);
                        });
    }

    private static L18nResourceBundle bundle(String content) throws IOException {
        byte[] bytes = content.getBytes(StandardCharsets.ISO_8859_1);
        return new L18nResourceBundle(new ByteArrayInputStream(bytes));
    }
}
