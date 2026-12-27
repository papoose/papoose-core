// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.net.URLStreamHandler;

/** */
public class URLStreamHandlerFactoryImplTest {
    private static final String PROPERTY = "java.protocol.handler.pkgs";
    private String saved;

    @Before
    public void saveProperty() {
        saved = System.getProperty(PROPERTY);
    }

    @After
    public void restoreProperty() {
        if (saved == null) {
            System.clearProperty(PROPERTY);
        } else {
            System.setProperty(PROPERTY, saved);
        }
    }

    @Test
    public void testHandlerFromPackagePrefix() {
        System.setProperty(PROPERTY, "org.example.missing|org.papoose.core.testprotocol");

        URLStreamHandler handler =
                new URLStreamHandlerFactoryImpl(new URLStreamHandlerServiceImpl())
                        .createURLStreamHandler("papoosetest");

        assertTrue(handler instanceof org.papoose.core.testprotocol.papoosetest.Handler);
    }

    @Test
    public void usesFirstPackageThatHasHandler() {
        System.setProperty(
                PROPERTY, "org.papoose.core.testprotocol | org.papoose.core.testprotocol2");

        URLStreamHandler handler =
                new URLStreamHandlerFactoryImpl(new URLStreamHandlerServiceImpl())
                        .createURLStreamHandler("papoosetest");

        assertTrue(handler instanceof org.papoose.core.testprotocol.papoosetest.Handler);
    }

    @Test
    public void testUnsetProperty() {
        System.clearProperty(PROPERTY);

        URLStreamHandler handler =
                new URLStreamHandlerFactoryImpl(new URLStreamHandlerServiceImpl())
                        .createURLStreamHandler("papoosetest");

        assertTrue(handler instanceof ServiceBasedURLStreamHandler);
    }

    @Test
    public void builtInHttpHandlerIsNotReplacedByServiceProxy() {
        System.clearProperty(PROPERTY);

        URLStreamHandler handler =
                new URLStreamHandlerFactoryImpl(new URLStreamHandlerServiceImpl())
                        .createURLStreamHandler("http");

        assertFalse(handler instanceof ServiceBasedURLStreamHandler);
    }
}
