// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.io.IOException;
import java.io.InputStream;
import java.net.ContentHandler;
import java.net.URLConnection;

/** */
class ContentHandlerNotFound extends ContentHandler {
    private static final InputStream EMPTY_STREAM =
            new InputStream() {
                public int read() throws IOException {
                    return -1;
                }
            };

    public Object getContent(URLConnection urlc) throws IOException {
        return EMPTY_STREAM;
    }
}
