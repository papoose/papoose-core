// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.protocols.resource;

import org.papoose.core.BundleManager;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;

/**
 * A URL connection that reads a resource of one generation of a bundle. The path of the URL,
 * without the first character, is the path of the resource.
 */
public class ResourceUrlConnection extends URLConnection {
    private final BundleManager bundleManager;
    private final long bundleId;
    private final int generation;
    private final int location;
    private InputStream inputStream;

    /**
     * Creates a connection to a resource of one generation of a bundle.
     *
     * @param url the URL that this connection opens
     * @param bundleManager the bundle manager that supplies the input stream
     * @param bundleId the ID of the bundle
     * @param generation the generation of the bundle
     * @param location the location value that the bundle manager passes to the archive store
     */
    public ResourceUrlConnection(
            URL url, BundleManager bundleManager, long bundleId, int generation, int location) {
        super(url);

        assert url != null;
        assert bundleManager != null;
        assert bundleId >= 0;
        assert generation >= 0;
        assert location >= 0;

        this.bundleManager = bundleManager;
        this.bundleId = bundleId;
        this.generation = generation;
        this.location = location;
    }

    @Override
    public synchronized void connect() throws IOException {
        if (connected) {
            return;
        }

        inputStream =
                bundleManager.getInputStreamForResource(
                        bundleId, generation, location, url.getPath().substring(1));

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
