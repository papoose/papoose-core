// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.io.IOException;
import java.net.ContentHandler;
import java.net.URLConnection;


/**
 *
 */
class ServiceBasedContentHandler extends ContentHandler
{
    private final URLStreamHandlerServiceImpl owner;
    private final String mimetype;

    ServiceBasedContentHandler(URLStreamHandlerServiceImpl owner, String mimetype)
    {
        assert owner != null;
        assert mimetype != null;

        this.owner = owner;
        this.mimetype = mimetype;
    }

    public Object getContent(URLConnection urlc) throws IOException
    {
        return owner.lookupContentHandler(mimetype).getContent(urlc);
    }
}
