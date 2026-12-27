// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceReference;

import java.io.IOException;
import java.io.InputStream;
import java.net.ContentHandler;

/** Tests the content handler proxy that forwards to content handler services. */
public class ServiceBasedContentHandlerTest {
    private final FakeServiceRegistry registry = new FakeServiceRegistry();
    private final URLStreamHandlerServiceImpl owner = new URLStreamHandlerServiceImpl();

    @Before
    public void track() throws InvalidSyntaxException {
        owner.track(registry.context());
    }

    @After
    public void unregisterAll() {
        registry.unregisterAll();
    }

    @Test
    public void proxyReturnsInputStreamAfterHandlerIsUnregistered() throws IOException {
        ServiceBasedContentHandler proxy = new ServiceBasedContentHandler(owner, "papoose/d");
        FakeContentHandler handler = new FakeContentHandler();
        ServiceReference reference = registry.registerContentHandler(handler, "papoose/d", 0);
        FakeConnection connection = new FakeConnection(null, new byte[] {7});

        assertSame(handler.content(), proxy.getContent(connection));

        registry.unregister(reference);

        Object content = proxy.getContent(connection);

        assertSame(connection.getInputStream(), content);
        assertEquals(7, ((InputStream) content).read());
    }

    @Test
    public void proxyReturnsInputStreamUntilHandlerIsRegistered() throws IOException {
        ContentHandler proxy =
                new ContentHandlerFactoryImpl(owner).createContentHandler("papoose/e");
        FakeConnection connection = new FakeConnection(null, new byte[0]);

        assertSame(connection.getInputStream(), proxy.getContent(connection));

        FakeContentHandler handler = new FakeContentHandler();
        registry.registerContentHandler(handler, "papoose/e", 0);

        assertSame(handler.content(), proxy.getContent(connection));
    }

    @Test
    public void proxyReturnsContentOfRegisteredHandler() throws IOException {
        FakeContentHandler high = new FakeContentHandler();
        FakeContentHandler low = new FakeContentHandler();
        registry.registerContentHandler(low, "papoose/f", 5);
        registry.registerContentHandler(high, "papoose/f", 10);
        FakeConnection connection = new FakeConnection(null, new byte[0]);

        Object content = new ServiceBasedContentHandler(owner, "papoose/f").getContent(connection);

        assertSame(high.content(), content);
    }
}
