// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.io.IOException;
import java.net.ContentHandler;
import java.net.URLConnection;

/** A content handler that returns the input stream of the connection as the content. */
class ContentHandlerNotFound extends ContentHandler {
    /**
     * Returns the input stream of the connection.
     *
     * @param urlc the connection
     * @return the input stream of the connection
     * @throws IOException if the connection cannot open the input stream
     */
    public Object getContent(URLConnection urlc) throws IOException {
        return urlc.getInputStream();
    }
}
