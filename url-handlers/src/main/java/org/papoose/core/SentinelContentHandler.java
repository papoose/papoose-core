// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.io.IOException;
import java.net.ContentHandler;
import java.net.URLConnection;


/**
 *
 */
class SentinelContentHandler extends ContentHandler
{
    final static String TEST_CONTENT_TYPE = "zaq1xsw2cde3vfr4/mju7nhy6bgt5";

    public Object getContent(URLConnection urlc) throws IOException
    {
        return new Object();
    }
}
