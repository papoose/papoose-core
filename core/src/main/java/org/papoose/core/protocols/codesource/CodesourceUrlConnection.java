// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.protocols.codesource;

import org.papoose.core.BundleManager;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;

/** A URL connection that reads the code source of one generation of a bundle. */
public class CodesourceUrlConnection extends URLConnection {
    private final BundleManager bundleManager;
    private final long bundleId;
    private final int generation;
    private InputStream inputStream;

    /**
     * Creates a connection to the code source of one generation of a bundle.
     *
     * @param url the URL that this connection opens
     * @param bundleManager the bundle manager that supplies the input stream
     * @param bundleId the ID of the bundle
     * @param generation the generation of the bundle
     */
    public CodesourceUrlConnection(
            URL url, BundleManager bundleManager, long bundleId, int generation) {
        super(url);

        assert url != null;
        assert bundleManager != null;
        assert bundleId >= 0;
        assert generation >= 0;

        this.bundleManager = bundleManager;
        this.bundleId = bundleId;
        this.generation = generation;
    }

    @Override
    public synchronized void connect() throws IOException {
        if (connected) {
            return;
        }

        inputStream = bundleManager.getInputStreamForCodesource(bundleId, generation);

        connected = true;
    }

    @Override
    public synchronized InputStream getInputStream() throws IOException {
        if (connected) {
            return inputStream;
        } else {
            connect();
            return inputStream;
        }
    }
}
