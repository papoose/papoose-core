// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.protocols.codesource;

import java.io.IOException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;

import org.papoose.core.UrlUtils;


/**
 * This URLStreamHandler will be used if our URLStreamHandlerFactory has not
 * been registered w/ URL.
 *
 * @see org.papoose.core.ServiceURLStreamHandlerFactory
 */
public class Handler extends URLStreamHandler
{
    protected URLConnection openConnection(URL url) throws IOException
    {
        return UrlUtils.allocateCodesourceConnection(url);
    }

    @Override
    protected int hashCode(URL url)
    {
        int hash = super.hashCode(url);

        hash += url.getUserInfo().hashCode();

        return hash;
    }
}
