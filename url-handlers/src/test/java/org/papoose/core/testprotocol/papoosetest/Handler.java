// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.testprotocol.papoosetest;

import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;


/**
 * A stub handler that URLStreamHandlerFactoryImplTest finds by package prefix.
 */
public class Handler extends URLStreamHandler
{
    protected URLConnection openConnection(URL url)
    {
        throw new UnsupportedOperationException();
    }
}
