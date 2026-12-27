// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.service.url.URLStreamHandlerService;
import org.osgi.service.url.URLStreamHandlerSetter;

import java.io.IOException;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.Proxy;
import java.net.URL;
import java.net.URLConnection;

/** */
class URLStreamHandlerNotFound implements URLStreamHandlerService {
    public URLConnection openConnection(URL u) throws IOException {
        throw new MalformedURLException("No service registered to handle protocol");
    }

    /**
     * Throws {@code MalformedURLException}. The URL stream handler proxy calls this method by
     * reflection.
     *
     * @param u the URL
     * @param p the proxy
     * @return never
     * @throws IOException always, as a {@code MalformedURLException}
     */
    public URLConnection openConnection(URL u, Proxy p) throws IOException {
        throw new MalformedURLException("No service registered to handle protocol");
    }

    public String toExternalForm(URL u) {
        throw new IllegalStateException("No service registered to handle protocol");
    }

    public boolean hostsEqual(URL u1, URL u2) {
        throw new IllegalStateException("No service registered to handle protocol");
    }

    public InetAddress getHostAddress(URL u) {
        throw new IllegalStateException("No service registered to handle protocol");
    }

    public boolean sameFile(URL u1, URL u2) {
        throw new IllegalStateException("No service registered to handle protocol");
    }

    public int hashCode(URL u) {
        throw new IllegalStateException("No service registered to handle protocol");
    }

    public boolean equals(URL u1, URL u2) {
        throw new IllegalStateException("No service registered to handle protocol");
    }

    public int getDefaultPort() {
        throw new IllegalStateException("No service registered to handle protocol");
    }

    public void parseURL(
            URLStreamHandlerSetter urlStreamHandlerSetter, URL url, String s, int i, int i1) {
        throw new IllegalStateException("No service registered to handle protocol");
    }
}
