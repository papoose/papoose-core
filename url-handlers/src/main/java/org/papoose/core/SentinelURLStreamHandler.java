// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;


/**
 *
 */
class SentinelURLStreamHandler extends URLStreamHandler
{
    final static String TEST_PROTOCOL = "zaq1xsw2cde3vfr4";

    protected URLConnection openConnection(URL u) throws IOException
    {
        return new URLConnection(u)
        {
            public void connect() throws IOException
            {
            }

            @Override
            public InputStream getInputStream() throws IOException
            {
                return new InputStream()
                {
                    public int read() throws IOException
                    {
                        return -1;
                    }
                };
            }

            @Override
            public String getContentType()
            {
                return SentinelContentHandler.TEST_CONTENT_TYPE;
            }
        };
    }
}
