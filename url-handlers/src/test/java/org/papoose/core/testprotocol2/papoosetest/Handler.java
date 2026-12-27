// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.testprotocol2.papoosetest;

import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;

/** A second stub handler for the scheme of the handler in {@code testprotocol}. */
public class Handler extends URLStreamHandler {
    protected URLConnection openConnection(URL url) {
        throw new UnsupportedOperationException();
    }
}
