// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.net.URLStreamHandler;
import java.net.URLStreamHandlerFactory;
import java.security.AccessController;
import java.security.PrivilegedAction;

/** */
class ServiceURLStreamHandlerFactory implements URLStreamHandlerFactory {
    private static final String PROTOCOL_PATH_PROPERTY = "java.protocol.handler.pkgs";
    private static final String PAPOOSE_PREFIX = "org.papoose.core.protocols";
    private static final String SUN_PREFIX = "sun.net.www.protocol";

    public URLStreamHandler createURLStreamHandler(String protocol) {
        String packagePrefixList = PAPOOSE_PREFIX + "|";

        packagePrefixList +=
                AccessController.doPrivileged(
                        (PrivilegedAction<String>)
                                () -> {
                                    String prefixList =
                                            System.getProperty(PROTOCOL_PATH_PROPERTY, "");
                                    if (!prefixList.equals("")) {
                                        prefixList += "|";
                                    }
                                    prefixList += SUN_PREFIX;
                                    return prefixList;
                                });

        URLStreamHandler handler = null;

        for (String packagePrefix : packagePrefixList.split("\\|")) {
            packagePrefix = packagePrefix.trim();

            try {
                String clsName = packagePrefix + "." + protocol + ".Handler";
                Class<?> clazz = null;
                try {
                    clazz = Class.forName(clsName);
                } catch (ClassNotFoundException e) {
                    ClassLoader classLoader = ClassLoader.getSystemClassLoader();
                    if (classLoader != null) {
                        clazz = classLoader.loadClass(clsName);
                    }
                }
                if (clazz != null) {
                    return (URLStreamHandler) clazz.newInstance();
                }
            } catch (ReflectiveOperationException | ClassCastException ignored) {
            }
        }
        throw new InternalError("could not load " + protocol + "system protocol handler");
    }
}
