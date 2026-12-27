// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;

/** A URL connection for tests. Each call to {@link #getInputStream} returns the same stream. */
final class FakeConnection extends URLConnection {
    private final InputStream stream;

    /**
     * Creates a connection.
     *
     * @param url the URL of the connection, or {@code null}
     * @param data the bytes of the stream
     */
    FakeConnection(URL url, byte[] data) {
        super(url);
        this.stream = new ByteArrayInputStream(data);
    }

    @Override
    public void connect() {}

    @Override
    public InputStream getInputStream() {
        return stream;
    }
}
