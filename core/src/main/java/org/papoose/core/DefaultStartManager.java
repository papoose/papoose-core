// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.BundleException;

import org.papoose.core.spi.StartManager;

/**
 * A simple default start manager that simply passes the request to start a
 * bundle to the bundle manager.
 */
public class DefaultStartManager implements StartManager
{
    private final BundleManager bundleManager;

    /**
     * Creates a start manager that sends start and stop requests to the given
     * bundle manager.
     *
     * @param bundleManager the bundle manager, which must not be {@code null}
     */
    public DefaultStartManager(BundleManager bundleManager)
    {
        assert bundleManager != null;

        this.bundleManager = bundleManager;
    }

    public void start(BundleGeneration bundle, int options) throws BundleException
    {
        bundleManager.beginStart(bundle, options);
    }

    public void stop(BundleGeneration bundle, int options) throws BundleException
    {
        bundleManager.beginStop(bundle, options);
    }

    public void setStartLevel(int startlevel)
    {
    }
}
