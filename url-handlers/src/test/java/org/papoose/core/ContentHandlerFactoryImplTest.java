// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.net.ContentHandler;

/** */
public class ContentHandlerFactoryImplTest {
    private static final String PROPERTY = "java.content.handler.pkgs";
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
        System.setProperty(PROPERTY, "org.example.missing|org.papoose.core.testcontent");

        ContentHandler handler =
                new ContentHandlerFactoryImpl(new URLStreamHandlerServiceImpl())
                        .createContentHandler("application/papoosetest");

        assertTrue(handler instanceof org.papoose.core.testcontent.application.papoosetest);
    }

    @Test
    public void usesFirstPackageThatHasHandler() {
        System.setProperty(
                PROPERTY, "org.papoose.core.testcontent | org.papoose.core.testcontent2");

        ContentHandler handler =
                new ContentHandlerFactoryImpl(new URLStreamHandlerServiceImpl())
                        .createContentHandler("application/papoosetest");

        assertTrue(handler instanceof org.papoose.core.testcontent.application.papoosetest);
    }

    @Test
    public void testUnsetProperty() {
        System.clearProperty(PROPERTY);

        ContentHandler handler =
                new ContentHandlerFactoryImpl(new URLStreamHandlerServiceImpl())
                        .createContentHandler("application/papoosetest");

        assertTrue(handler instanceof ServiceBasedContentHandler);
    }
}
