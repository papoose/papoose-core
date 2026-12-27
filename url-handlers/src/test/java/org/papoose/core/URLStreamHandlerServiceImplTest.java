// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceReference;
import org.osgi.service.url.URLConstants;
import org.osgi.service.url.URLStreamHandlerService;

import java.util.Hashtable;

/** Tests the tracking and the lookup of URL stream handler and content handler services. */
public class URLStreamHandlerServiceImplTest {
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
    public void registeredUrlStreamHandlerServiceIsFound() {
        FakeUrlService service = new FakeUrlService();
        registry.registerUrlHandler(service, "papoosea", 0);

        assertSame(service, owner.lookupUrlStreamHandler("papoosea"));
    }

    @Test
    public void registeredContentHandlerIsFound() {
        FakeContentHandler handler = new FakeContentHandler();
        registry.registerContentHandler(handler, "papoose/a", 0);

        assertSame(handler, owner.lookupContentHandler("papoose/a"));
    }

    @Test
    public void protocolPropertyStringArrayNamesEachScheme() {
        FakeUrlService service = new FakeUrlService();
        registry.registerUrlHandler(service, new String[] {"papooseb", "papoosec"}, 0);

        assertSame(service, owner.lookupUrlStreamHandler("papooseb"));
        assertSame(service, owner.lookupUrlStreamHandler("papoosec"));
    }

    @Test
    public void mimeTypePropertyStringArrayNamesEachType() {
        FakeContentHandler handler = new FakeContentHandler();
        registry.registerContentHandler(handler, new String[] {"papoose/b", "papoose/c"}, 0);

        assertSame(handler, owner.lookupContentHandler("papoose/b"));
        assertSame(handler, owner.lookupContentHandler("papoose/c"));
    }

    @Test
    public void lookupReturnsServiceOfRequestedSchemeOnly() {
        FakeUrlService a = new FakeUrlService();
        FakeUrlService b = new FakeUrlService();
        registry.registerUrlHandler(a, "papoosed", 0);
        registry.registerUrlHandler(b, "papoosee", 0);

        assertSame(a, owner.lookupUrlStreamHandler("papoosed"));
        assertSame(b, owner.lookupUrlStreamHandler("papoosee"));
        assertTrue(owner.lookupUrlStreamHandler("papoosef") instanceof URLStreamHandlerNotFound);
    }

    @Test
    public void unregisteredServiceIsNotFound() {
        FakeUrlService a = new FakeUrlService();
        FakeUrlService b = new FakeUrlService();
        ServiceReference referenceA = registry.registerUrlHandler(a, "papooseh", 10);
        ServiceReference referenceB = registry.registerUrlHandler(b, "papooseh", 5);

        registry.unregister(referenceA);

        assertSame(b, owner.lookupUrlStreamHandler("papooseh"));

        registry.unregister(referenceB);

        assertTrue(owner.lookupUrlStreamHandler("papooseh") instanceof URLStreamHandlerNotFound);
    }

    @Test
    public void unregisteredContentHandlerIsNotFound() {
        FakeContentHandler a = new FakeContentHandler();
        FakeContentHandler b = new FakeContentHandler();
        ServiceReference referenceA = registry.registerContentHandler(a, "papoose/h", 10);
        ServiceReference referenceB = registry.registerContentHandler(b, "papoose/h", 5);

        registry.unregister(referenceA);

        assertSame(b, owner.lookupContentHandler("papoose/h"));

        registry.unregister(referenceB);

        assertTrue(owner.lookupContentHandler("papoose/h") instanceof ContentHandlerNotFound);
    }

    @Test
    public void lookupReturnsHighestRankedService() {
        FakeUrlService high = new FakeUrlService();
        FakeUrlService low = new FakeUrlService();
        registry.registerUrlHandler(high, "papoosei", 10);
        registry.registerUrlHandler(low, "papoosei", 5);
        registry.registerUrlHandler(low, "papoosej", 5);
        registry.registerUrlHandler(high, "papoosej", 10);

        assertSame(high, owner.lookupUrlStreamHandler("papoosei"));
        assertSame(high, owner.lookupUrlStreamHandler("papoosej"));
    }

    @Test
    public void lookupFollowsRankingChange() {
        FakeUrlService first = new FakeUrlService();
        FakeUrlService second = new FakeUrlService();
        registry.registerUrlHandler(first, new String[] {"papoosek", "papoosel"}, 10);
        ServiceReference reference = registry.registerUrlHandler(second, "papoosek", 5);

        registry.setRanking(reference, 15);

        assertSame(second, owner.lookupUrlStreamHandler("papoosek"));
        assertSame(first, owner.lookupUrlStreamHandler("papoosel"));
    }

    @Test
    public void contentLookupFollowsRankingChange() {
        FakeContentHandler first = new FakeContentHandler();
        FakeContentHandler second = new FakeContentHandler();
        registry.registerContentHandler(first, "papoose/k", 10);
        ServiceReference reference = registry.registerContentHandler(second, "papoose/k", 5);

        registry.setRanking(reference, 15);

        assertSame(second, owner.lookupContentHandler("papoose/k"));
    }

    @Test
    public void serviceThatStopsMatchingDuringAddIsReleased() {
        FakeUrlService service = new FakeUrlService();
        Hashtable<String, Object> without = new Hashtable<>();
        ServiceReference reference =
                registry.register(URLStreamHandlerService.class.getName(), service, without);
        Hashtable<String, Object> with = new Hashtable<>();
        with.put(URLConstants.URL_HANDLER_PROTOCOL, "papoosen");

        registry.onNextGetService(() -> registry.setProperties(reference, without));
        registry.setProperties(reference, with);

        assertEquals(0, registry.useCount(reference));
    }

    @Test
    public void serviceThatMatchesAgainDuringFilterCheckIsFound() {
        FakeUrlService service = new FakeUrlService();
        Hashtable<String, Object> without = new Hashtable<>();
        ServiceReference reference =
                registry.register(URLStreamHandlerService.class.getName(), service, without);
        Hashtable<String, Object> with = new Hashtable<>();
        with.put(URLConstants.URL_HANDLER_PROTOCOL, "papooseo");

        registry.onNextGetService(
                () -> {
                    registry.setProperties(reference, without);
                    registry.onNextGetProperty(
                            URLConstants.URL_HANDLER_PROTOCOL,
                            () -> registry.setProperties(reference, with));
                });
        registry.setProperties(reference, with);

        assertSame(service, owner.lookupUrlStreamHandler("papooseo"));
        assertEquals(1, registry.useCount(reference));
    }

    @Test
    public void servicesOfEqualRankingAreAllTracked() {
        FakeUrlService first = new FakeUrlService();
        FakeUrlService second = new FakeUrlService();
        ServiceReference reference = registry.registerUrlHandler(first, "papoosem", 3);
        registry.registerUrlHandler(second, "papoosem", 3);

        assertSame(first, owner.lookupUrlStreamHandler("papoosem"));

        registry.unregister(reference);

        assertSame(second, owner.lookupUrlStreamHandler("papoosem"));
    }
}
