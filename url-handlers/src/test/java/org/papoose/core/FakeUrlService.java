// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.service.url.AbstractURLStreamHandlerService;

import java.net.URL;
import java.net.URLConnection;

/** A URL stream handler service for tests. It opens a {@link FakeConnection}. */
public class FakeUrlService extends AbstractURLStreamHandlerService {
    private volatile URLConnection last;

    @Override
    public URLConnection openConnection(URL u) {
        last = new FakeConnection(u, new byte[0]);
        return last;
    }

    /**
     * Returns the connection that this service opened last.
     *
     * @return the last connection, or {@code null}
     */
    URLConnection last() {
        return last;
    }
}
