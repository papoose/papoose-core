// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceReference;
import org.osgi.service.url.AbstractURLStreamHandlerService;
import org.osgi.service.url.URLStreamHandlerService;
import org.osgi.service.url.URLStreamHandlerSetter;
import org.papoose.core.testservice.HiddenProxyServices;

import java.io.IOException;
import java.lang.reflect.ReflectPermission;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MalformedURLException;
import java.net.Proxy;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.security.Permission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Tests the URL stream handler proxy that forwards to URL stream handler services. */
public class ServiceBasedURLStreamHandlerTest {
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
    public void factoryProxyOpensConnectionOfRegisteredService() throws IOException {
        FakeUrlService service = new FakeUrlService();
        registry.registerUrlHandler(service, "papooseg", 0);

        URLStreamHandler handler =
                new URLStreamHandlerFactoryImpl(owner).createURLStreamHandler("papooseg");

        assertTrue(handler instanceof ServiceBasedURLStreamHandler);

        URL url = new URL(null, "papooseg://test", handler);
        URLConnection connection = url.openConnection();

        assertSame(service.last(), connection);
    }

    @Test
    public void proxyUsesServiceRegisteredAfterProxyCreation() throws IOException {
        ServiceBasedURLStreamHandler proxy = new ServiceBasedURLStreamHandler(owner, "papoosen");
        FakeUrlService service = new FakeUrlService();
        registry.registerUrlHandler(service, "papoosen", 0);

        URL url = new URL(null, "papoosen://test", proxy);
        URLConnection connection = url.openConnection();

        assertSame(service.last(), connection);
    }

    @Test
    public void proxyChangesToNewServiceWithHigherRanking() throws IOException {
        ServiceBasedURLStreamHandler proxy = new ServiceBasedURLStreamHandler(owner, "papooseo");
        FakeUrlService a = new FakeUrlService();
        registry.registerUrlHandler(a, "papooseo", 5);
        URL url = new URL(null, "papooseo://test", proxy);

        URLConnection first = url.openConnection();

        assertSame(a.last(), first);

        FakeUrlService b = new FakeUrlService();
        registry.registerUrlHandler(b, "papooseo", 10);

        URLConnection second = url.openConnection();

        assertSame(b.last(), second);

        FakeUrlService c = new FakeUrlService();
        registry.registerUrlHandler(c, "papooseo", 1);

        URLConnection third = url.openConnection();

        assertSame(b.last(), third);
    }

    @Test
    public void proxyForwardsEachMethodToService() throws IOException {
        ServiceBasedURLStreamHandler proxy = new ServiceBasedURLStreamHandler(owner, "papoosep");
        RecordingService service = new RecordingService();
        registry.registerUrlHandler(service, "papoosep", 0);
        URL url = new URL(null, "papoosep://test", proxy);

        assertSame(proxy, service.setter);

        proxy.openConnection(url);
        proxy.toExternalForm(url);
        proxy.equals(url, url);
        proxy.hashCode(url);
        proxy.sameFile(url, url);
        proxy.hostsEqual(url, url);
        proxy.getHostAddress(url);
        proxy.getDefaultPort();

        List<String> expected =
                Arrays.asList(
                        "parseURL",
                        "openConnection",
                        "toExternalForm",
                        "equals",
                        "hashCode",
                        "sameFile",
                        "hostsEqual",
                        "getHostAddress",
                        "getDefaultPort");
        assertEquals(expected, service.calls);
    }

    @Test
    public void proxyStopsForwardingWhenServiceIsUnregistered() throws IOException {
        ServiceBasedURLStreamHandler proxy = new ServiceBasedURLStreamHandler(owner, "papooseq");
        RecordingService service = new RecordingService();
        ServiceReference reference = registry.registerUrlHandler(service, "papooseq", 0);
        proxy.getDefaultPort();

        registry.unregister(reference);

        try {
            proxy.getDefaultPort();
            fail("Expected IllegalStateException");
        } catch (IllegalStateException expected) {
            // The proxy has no service.
        }

        assertEquals(Arrays.asList("getDefaultPort"), service.calls);
    }

    @Test
    public void proxyUsesServiceRegisteredAfterUnregistration() throws IOException {
        ServiceBasedURLStreamHandler proxy = new ServiceBasedURLStreamHandler(owner, "papooser");
        FakeUrlService a = new FakeUrlService();
        ServiceReference reference = registry.registerUrlHandler(a, "papooser", 0);
        URL url = new URL(null, "papooser://test", proxy);

        registry.unregister(reference);

        try {
            url.openConnection();
            fail("Expected MalformedURLException");
        } catch (MalformedURLException expected) {
            // The proxy has no service.
        }

        FakeUrlService b = new FakeUrlService();
        registry.registerUrlHandler(b, "papooser", 0);

        URLConnection connection = url.openConnection();

        assertSame(b.last(), connection);
    }

    @Test
    public void proxyWithoutServiceFailsUrlCreationWithMalformedUrl() throws IOException {
        ServiceBasedURLStreamHandler proxy = new ServiceBasedURLStreamHandler(owner, "papooses");
        ServiceReference reference =
                registry.registerUrlHandler(new FakeUrlService(), "papooses", 0);

        new URL(null, "papooses://test", proxy);

        registry.unregister(reference);

        try {
            new URL(null, "papooses://test", proxy);
            fail("Expected MalformedURLException");
        } catch (MalformedURLException expected) {
            // The proxy has no service.
        }
    }

    @Test
    public void proxyWithoutServiceThrowsMalformedUrlOrIllegalState() throws IOException {
        ServiceBasedURLStreamHandler proxy = new ServiceBasedURLStreamHandler(owner, "papooset");
        ServiceReference reference =
                registry.registerUrlHandler(new FakeUrlService(), "papooset", 0);
        URL url = new URL(null, "papooset://test", proxy);

        registry.unregister(reference);

        try {
            url.openConnection();
            fail("Expected MalformedURLException");
        } catch (MalformedURLException expected) {
            // The proxy has no service.
        }
        try {
            url.openConnection(Proxy.NO_PROXY);
            fail("Expected MalformedURLException");
        } catch (MalformedURLException expected) {
            // The proxy has no service.
        }
        try {
            url.toExternalForm();
            fail("Expected IllegalStateException");
        } catch (IllegalStateException expected) {
            // The proxy has no service.
        }
    }

    @Test
    public void proxyCallsPublicOpenConnectionWithProxy() throws IOException {
        ServiceBasedURLStreamHandler proxy = new ServiceBasedURLStreamHandler(owner, "papooseu");
        ProxyAwareService service = new ProxyAwareService();
        registry.registerUrlHandler(service, "papooseu", 0);
        URL url = new URL(null, "papooseu://test", proxy);
        Proxy p = new Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("localhost", 1));

        URLConnection connection = url.openConnection(p);

        assertSame(service.last(), connection);
        assertSame(url, service.url);
        assertEquals(p, service.proxy);
    }

    @Test
    public void proxyCallsOpenConnectionWithProxyOfNonPublicClass() throws IOException {
        ServiceBasedURLStreamHandler proxy = new ServiceBasedURLStreamHandler(owner, "papoosev");
        List<Object> received = new ArrayList<>();
        URLConnection result = new FakeConnection(null, new byte[0]);
        AbstractURLStreamHandlerService service = HiddenProxyServices.create(result, received);
        registry.registerUrlHandler(service, "papoosev", 0);
        URL url = new URL(null, "papoosev://test", proxy);

        URLConnection connection = url.openConnection(Proxy.NO_PROXY);

        assertSame(result, connection);
        assertEquals(Arrays.asList(url, Proxy.NO_PROXY), received);
    }

    @Test
    public void proxyCallsOpenConnectionWithProxyOfPublicClassWithoutAccessCheckSuppression()
            throws IOException {
        ServiceBasedURLStreamHandler proxy = new ServiceBasedURLStreamHandler(owner, "papoosey");
        ProxyAwareService service = new ProxyAwareService();
        registry.registerUrlHandler(service, "papoosey", 0);
        URL url = new URL(null, "papoosey://test", proxy);

        URLConnection connection;
        SecurityManager previous = denyAccessCheckSuppression();
        try {
            connection = url.openConnection(Proxy.NO_PROXY);
        } finally {
            System.setSecurityManager(previous);
        }

        assertSame(service.last(), connection);
    }

    @Test
    public void proxyThrowsUnsupportedOperationWhenAccessCheckSuppressionFails()
            throws IOException {
        ServiceBasedURLStreamHandler proxy = new ServiceBasedURLStreamHandler(owner, "papoosez");
        List<Object> received = new ArrayList<>();
        URLConnection result = new FakeConnection(null, new byte[0]);
        AbstractURLStreamHandlerService service = HiddenProxyServices.create(result, received);
        registry.registerUrlHandler(service, "papoosez", 0);
        URL url = new URL(null, "papoosez://test", proxy);

        SecurityManager previous = denyAccessCheckSuppression();
        try {
            url.openConnection(Proxy.NO_PROXY);
            fail("Expected UnsupportedOperationException");
        } catch (UnsupportedOperationException expected) {
            // The service method is not accessible.
        } finally {
            System.setSecurityManager(previous);
        }

        assertTrue(received.isEmpty());
    }

    @Test
    public void proxyWithoutServiceThrowsMalformedUrlWithoutAccessCheckSuppression()
            throws IOException {
        ServiceBasedURLStreamHandler proxy = new ServiceBasedURLStreamHandler(owner, "papooseab");
        ServiceReference reference =
                registry.registerUrlHandler(new FakeUrlService(), "papooseab", 0);
        URL url = new URL(null, "papooseab://test", proxy);

        registry.unregister(reference);

        SecurityManager previous = denyAccessCheckSuppression();
        try {
            url.openConnection(Proxy.NO_PROXY);
            fail("Expected MalformedURLException");
        } catch (MalformedURLException expected) {
            // The proxy has no service.
        } finally {
            System.setSecurityManager(previous);
        }
    }

    /**
     * Installs a security manager that denies {@code suppressAccessChecks} and permits all other
     * permissions.
     *
     * @return the security manager that was installed before
     */
    private static SecurityManager denyAccessCheckSuppression() {
        SecurityManager previous = System.getSecurityManager();
        System.setSecurityManager(
                new SecurityManager() {
                    @Override
                    public void checkPermission(Permission perm) {
                        if (perm instanceof ReflectPermission
                                && "suppressAccessChecks".equals(perm.getName())) {
                            throw new SecurityException("suppressAccessChecks denied");
                        }
                    }

                    @Override
                    public void checkPermission(Permission perm, Object context) {
                        checkPermission(perm);
                    }
                });
        return previous;
    }

    @Test
    public void proxyRethrowsIoExceptionFromOpenConnectionWithProxy() throws IOException {
        ServiceBasedURLStreamHandler proxy = new ServiceBasedURLStreamHandler(owner, "papoosew");
        ProxyAwareService service = new ProxyAwareService();
        service.failure = new IOException("test");
        registry.registerUrlHandler(service, "papoosew", 0);
        URL url = new URL(null, "papoosew://test", proxy);

        try {
            url.openConnection(Proxy.NO_PROXY);
            fail("Expected IOException");
        } catch (IOException e) {
            assertSame(service.failure, e);
        }
    }

    @Test
    public void proxyThrowsUnsupportedOperationWithoutProxyMethod() throws IOException {
        ServiceBasedURLStreamHandler proxy = new ServiceBasedURLStreamHandler(owner, "papoosex");
        registry.registerUrlHandler(new FakeUrlService(), "papoosex", 0);
        URL url = new URL(null, "papoosex://test", proxy);

        try {
            url.openConnection(Proxy.NO_PROXY);
            fail("Expected UnsupportedOperationException");
        } catch (UnsupportedOperationException expected) {
            // The service has no public openConnection(URL, Proxy) method.
        }
    }

    /** A URL stream handler service with a public {@code openConnection(URL, Proxy)} method. */
    public static class ProxyAwareService extends FakeUrlService {
        private volatile URL url;
        private volatile Proxy proxy;
        private volatile IOException failure;

        @Override
        public URLConnection openConnection(URL u, Proxy p) throws IOException {
            if (failure != null) {
                throw failure;
            }

            url = u;
            proxy = p;
            return openConnection(u);
        }
    }

    /** A URL stream handler service that records the name of each method call. */
    private static final class RecordingService implements URLStreamHandlerService {
        private final List<String> calls = new ArrayList<>();
        private URLStreamHandlerSetter setter;

        public URLConnection openConnection(URL u) {
            calls.add("openConnection");
            return new FakeConnection(u, new byte[0]);
        }

        public void parseURL(URLStreamHandlerSetter s, URL u, String spec, int start, int limit) {
            calls.add("parseURL");
            setter = s;
        }

        public String toExternalForm(URL u) {
            calls.add("toExternalForm");
            return "";
        }

        public boolean equals(URL u1, URL u2) {
            calls.add("equals");
            return true;
        }

        public int getDefaultPort() {
            calls.add("getDefaultPort");
            return 0;
        }

        public InetAddress getHostAddress(URL u) {
            calls.add("getHostAddress");
            return null;
        }

        public int hashCode(URL u) {
            calls.add("hashCode");
            return 0;
        }

        public boolean hostsEqual(URL u1, URL u2) {
            calls.add("hostsEqual");
            return true;
        }

        public boolean sameFile(URL u1, URL u2) {
            calls.add("sameFile");
            return true;
        }
    }
}
