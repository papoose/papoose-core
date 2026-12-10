// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.protocols.codesource;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;

import org.papoose.core.BundleManager;


/**
 *
 */
public class CodesourceUrlConnection extends URLConnection
{
    private final BundleManager bundleManager;
    private final long bundleId;
    private final int generation;
    private InputStream inputStream;

    public CodesourceUrlConnection(URL url, BundleManager bundleManager, long bundleId, int generation)
    {
        super(url);

        assert url != null;
        assert bundleManager != null;
        assert bundleId >= 0;
        assert generation >= 0;

        this.bundleManager = bundleManager;
        this.bundleId = bundleId;
        this.generation = generation;
    }

    public synchronized void connect() throws IOException
    {
        if (connected) return;

        inputStream = bundleManager.getInputStreamForCodesource(bundleId, generation);

        connected = true;
    }

    @Override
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
