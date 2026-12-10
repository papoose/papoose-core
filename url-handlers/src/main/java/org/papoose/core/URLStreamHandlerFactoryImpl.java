// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.net.URLStreamHandler;
import java.net.URLStreamHandlerFactory;

/**
 *
 */
class URLStreamHandlerFactoryImpl implements URLStreamHandlerFactory
{
    private final URLStreamHandlerServiceImpl owner;

    public URLStreamHandlerFactoryImpl(URLStreamHandlerServiceImpl owner)
    {
        assert owner != null;

        this.owner = owner;
    }

    public URLStreamHandler createURLStreamHandler(String protocol)
    {
        URLStreamHandler handler = null;
        if (SentinelURLStreamHandler.TEST_PROTOCOL.equals(protocol))
        {
            handler = new SentinelURLStreamHandler();
        }

        if (handler == null)
        {
            String packagePrefixList = System.getProperty("java.protocol.handler.pkgs", "");

            if (packagePrefixList.length() != 0) packagePrefixList += "|";

            packagePrefixList += "sun.net.www.protocol";

            String[] packagePrefixes = packagePrefixList.split("\\|");

            for (String packagePrefix : packagePrefixes)
            {
                packagePrefix = packagePrefix.trim();

                String className = packagePrefix + "." + protocol + ".Handler";

                try
                {
                    Class<?> clazz = null;
                    try
                    {
                        clazz = Class.forName(className);
                    }
                    catch (ClassNotFoundException e)
                    {
                        ClassLoader classLoader = ClassLoader.getSystemClassLoader();
                        if (classLoader != null)
                        {
                            clazz = classLoader.loadClass(className);
                        }
                    }

                    if (clazz != null)
                    {
                        handler = (URLStreamHandler) clazz.newInstance();
                    }
                }
                catch (ReflectiveOperationException | ClassCastException ignore)
                {
                }
            }
        }

        if (handler == null)
        {
            handler = new ServiceBasedURLStreamHandler(owner, protocol);
        }

        return handler;
    }
}
