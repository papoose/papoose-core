// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.net.ContentHandler;
import java.net.URLConnection;

/** A content handler for tests. It returns the same content object for each connection. */
final class FakeContentHandler extends ContentHandler {
    private final Object content = new Object();

    @Override
    public Object getContent(URLConnection urlc) {
        return content;
    }

    /**
     * Returns the content object of this handler.
     *
     * @return the content object
     */
    Object content() {
        return content;
    }
}
