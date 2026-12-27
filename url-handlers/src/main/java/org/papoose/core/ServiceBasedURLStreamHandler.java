// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.service.url.URLStreamHandlerService;
import org.osgi.service.url.URLStreamHandlerSetter;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.security.AccessController;
import java.security.PrivilegedAction;

/** */
class ServiceBasedURLStreamHandler extends URLStreamHandler implements URLStreamHandlerSetter {
    private final URLStreamHandlerServiceImpl owner;
    private final String protocol;

    ServiceBasedURLStreamHandler(URLStreamHandlerServiceImpl owner, String protocol) {
        assert owner != null;
        assert protocol != null;

        this.owner = owner;
        this.protocol = protocol;
    }

    protected URLConnection openConnection(URL u) throws IOException {
        return owner.lookupUrlStreamHandler(protocol).openConnection(u);
    }

    /**
     * Opens a connection through a proxy. This method calls the public {@code openConnection(URL,
     * Proxy)} method of the current service by reflection.
     *
     * @param u the URL
     * @param p the proxy
     * @return the connection that the service opens
     * @throws IOException if the service throws an {@code IOException}, or throws a checked
     *     exception of another type as the cause
     * @throws UnsupportedOperationException if the service has no public {@code openConnection(URL,
     *     Proxy)} method, or if the method is not accessible
     */
    @Override
    protected URLConnection openConnection(URL u, Proxy p) throws IOException {
        URLStreamHandlerService service = owner.lookupUrlStreamHandler(protocol);
        Class<?> serviceClass = service.getClass();

        Method method;
        try {
            method = serviceClass.getMethod("openConnection", URL.class, Proxy.class);
        } catch (NoSuchMethodException e) {
            throw new UnsupportedOperationException(
                    "Service has no public openConnection(URL, Proxy) method", e);
        }

        // A public method of a class that is not public is not accessible without setAccessible,
        // unless the class is in the same runtime package as this class.
        Class<?> declaringClass = method.getDeclaringClass();
        if (!Modifier.isPublic(declaringClass.getModifiers())
                && !isInSameRuntimePackage(declaringClass)) {
            try {
                AccessController.doPrivileged(
                        (PrivilegedAction<Void>)
                                () -> {
                                    method.setAccessible(true);
                                    return null;
                                });
            } catch (RuntimeException e) {
                throw new UnsupportedOperationException(
                        "Service openConnection(URL, Proxy) method cannot be made accessible", e);
            }
        }

        try {
            return (URLConnection) method.invoke(service, u, p);
        } catch (IllegalAccessException e) {
            throw new UnsupportedOperationException(
                    "Service openConnection(URL, Proxy) method is not accessible", e);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof IOException) {
                throw (IOException) cause;
            }
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new IOException(cause);
        }
    }

    /**
     * Returns true if a class has the same class loader and the same package name as this class.
     *
     * @param type the class to compare
     * @return true if the class is in the same runtime package as this class
     */
    private static boolean isInSameRuntimePackage(Class<?> type) {
        Class<?> self = ServiceBasedURLStreamHandler.class;
        if (type.getClassLoader() != self.getClassLoader()) {
            return false;
        }

        return packageName(type).equals(packageName(self));
    }

    /**
     * Returns the package name of a top-level or nested class.
     *
     * @param type the class
     * @return the package name, or an empty string for the unnamed package
     */
    private static String packageName(Class<?> type) {
        String name = type.getName();
        int index = name.lastIndexOf('.');
        return index < 0 ? "" : name.substring(0, index);
    }

    @Override
    @SuppressWarnings({"deprecation"})
    public void setURL(URL u, String protocol, String host, int port, String file, String ref) {
        super.setURL(u, protocol, host, port, file, ref);
    }

    @Override
    public void setURL(
            URL u,
            String protocol,
            String host,
            int port,
            String authority,
            String userInfo,
            String path,
            String query,
            String ref) {
        super.setURL(u, protocol, host, port, authority, userInfo, path, query, ref);
    }

    @Override
    protected String toExternalForm(URL u) {
        return owner.lookupUrlStreamHandler(protocol).toExternalForm(u);
    }

    @Override
    protected boolean hostsEqual(URL u1, URL u2) {
        return owner.lookupUrlStreamHandler(protocol).hostsEqual(u1, u2);
    }

    @Override
    protected InetAddress getHostAddress(URL u) {
        return owner.lookupUrlStreamHandler(protocol).getHostAddress(u);
    }

    @Override
    protected boolean sameFile(URL u1, URL u2) {
        return owner.lookupUrlStreamHandler(protocol).sameFile(u1, u2);
    }

    @Override
    protected int hashCode(URL u) {
        return owner.lookupUrlStreamHandler(protocol).hashCode(u);
    }

    @Override
    protected boolean equals(URL u1, URL u2) {
        return owner.lookupUrlStreamHandler(protocol).equals(u1, u2);
    }

    @Override
    protected int getDefaultPort() {
        return owner.lookupUrlStreamHandler(protocol).getDefaultPort();
    }

    @Override
    protected void parseURL(URL u, String spec, int start, int limit) {
        owner.lookupUrlStreamHandler(protocol).parseURL(this, u, spec, start, limit);
    }
}
