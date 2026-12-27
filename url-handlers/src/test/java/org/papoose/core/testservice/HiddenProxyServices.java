// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.testservice;

import org.osgi.service.url.AbstractURLStreamHandlerService;

import java.net.Proxy;
import java.net.URL;
import java.net.URLConnection;
import java.util.List;

/** Creates URL stream handler services whose class is not public. */
public final class HiddenProxyServices {
    private HiddenProxyServices() {}

    /**
     * Creates a service whose class is not public and has a public {@code openConnection(URL,
     * Proxy)} method.
     *
     * @param result the connection that {@code openConnection(URL, Proxy)} returns
     * @param received the list that receives the URL and the proxy of each call
     * @return the service
     */
    public static AbstractURLStreamHandlerService create(
            URLConnection result, List<Object> received) {
        return new HiddenService(result, received);
    }

    /** A service in a package other than {@code org.papoose.core}, with a class that is private. */
    private static final class HiddenService extends AbstractURLStreamHandlerService {
        private final URLConnection result;
        private final List<Object> received;

        HiddenService(URLConnection result, List<Object> received) {
            this.result = result;
            this.received = received;
        }

        @Override
        public URLConnection openConnection(URL u) {
            throw new UnsupportedOperationException();
        }

        /**
         * Records the URL and the proxy.
         *
         * @param u the URL
         * @param p the proxy
         * @return the connection given at creation
         */
        public URLConnection openConnection(URL u, Proxy p) {
            received.add(u);
            received.add(p);
            return result;
        }
    }
}
