// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.protocols.resource;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;

import org.papoose.core.BundleManager;


/**
 *
 */
public class ResourceUrlConnection extends URLConnection
{
    private final BundleManager bundleManager;
    private final long bundleId;
    private final int generation;
    private final int location;
    private InputStream inputStream;

    public ResourceUrlConnection(URL url, BundleManager bundleManager, long bundleId, int generation, int location)
    {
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

    public synchronized void connect() throws IOException
    {
        if (connected) return;

        inputStream = bundleManager.getInputStreamForResource(bundleId, generation, location, url.getPath().substring(1));

        connected = true;
    }

    public synchronized InputStream getInputStream() throws IOException
    {
        if (connected)
        {
            return inputStream;
        }
        else
        {
            connect();
            return inputStream;
        }
    }
}
