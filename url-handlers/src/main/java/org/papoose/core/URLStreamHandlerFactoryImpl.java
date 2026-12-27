// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.net.URLStreamHandler;
import java.net.URLStreamHandlerFactory;

/** */
class URLStreamHandlerFactoryImpl implements URLStreamHandlerFactory {
    private static final String JDK_PACKAGE_PREFIX = "sun.net.www.protocol";
    private final URLStreamHandlerServiceImpl owner;

    URLStreamHandlerFactoryImpl(URLStreamHandlerServiceImpl owner) {
        assert owner != null;

        this.owner = owner;
    }

    /**
     * Returns the handler for a protocol. The method first searches the packages of the {@code
     * java.protocol.handler.pkgs} system property and then the {@code sun.net.www.protocol}
     * package. If the Java runtime has a built-in handler class for the protocol and the method
     * cannot create an instance of it, the method returns {@code null}, and {@link java.net.URL}
     * uses its built-in handler. For other protocols, the method returns a handler that uses the
     * URL stream handler services of the framework.
     *
     * @param protocol the protocol
     * @return the handler, or {@code null} for a built-in handler of the Java runtime
     */
    public URLStreamHandler createURLStreamHandler(String protocol) {
        URLStreamHandler handler = null;
        boolean builtIn = false;
        if (SentinelURLStreamHandler.TEST_PROTOCOL.equals(protocol)) {
            handler = new SentinelURLStreamHandler();
        }

        if (handler == null) {
            String packagePrefixList = System.getProperty("java.protocol.handler.pkgs", "");

            if (packagePrefixList.length() != 0) {
                packagePrefixList += "|";
            }

            packagePrefixList += JDK_PACKAGE_PREFIX;

            String[] packagePrefixes = packagePrefixList.split("\\|");

            for (String packagePrefix : packagePrefixes) {
                packagePrefix = packagePrefix.trim();

                String className = packagePrefix + "." + protocol + ".Handler";

                try {
                    Class<?> clazz = null;
                    try {
                        clazz = Class.forName(className);
                    } catch (ClassNotFoundException e) {
                        ClassLoader classLoader = ClassLoader.getSystemClassLoader();
                        if (classLoader != null) {
                            clazz = classLoader.loadClass(className);
                        }
                    }

                    if (clazz != null) {
                        builtIn |= JDK_PACKAGE_PREFIX.equals(packagePrefix);
                        handler = (URLStreamHandler) clazz.newInstance();
                        break;
                    }
                } catch (ReflectiveOperationException | ClassCastException ignore) {
                    // This package prefix has no usable handler class.
                }
            }
        }

        if (handler == null && builtIn) {
            return null;
        }

        if (handler == null) {
            handler = new ServiceBasedURLStreamHandler(owner, protocol);
        }

        return handler;
    }
}
