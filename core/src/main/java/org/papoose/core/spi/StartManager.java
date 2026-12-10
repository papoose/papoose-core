// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import org.osgi.framework.BundleException;

import org.papoose.core.BundleGeneration;

/**
 * Receives the requests to start and stop bundles, and the changes to the
 * framework start level.
 */
public interface StartManager
{
    /**
     * Handles a request to start a bundle. The framework sends each request
     * from {@code Bundle.start(int)} to this method.
     *
     * @param bundle  the bundle generation to start
     * @param options the options that the caller gave to {@code Bundle.start(int)}
     * @throws BundleException if the start manager cannot start the bundle
     */
    public void start(BundleGeneration bundle, int options) throws BundleException;

    /**
     * Handles a request to stop a bundle. The framework sends each request
     * from {@code Bundle.stop(int)} to this method.
     *
     * @param bundle  the bundle generation to stop
     * @param options the options that the caller gave to {@code Bundle.stop(int)}
     * @throws BundleException if the start manager cannot stop the bundle
     */
    public void stop(BundleGeneration bundle, int options) throws BundleException;

    /**
     * Sets the framework start level. The framework calls this method with
     * its configured start level when it starts. The framework calls this
     * method with 0 when it stops.
     *
     * @param startlevel the new start level
     */
    public void setStartLevel(int startlevel);
}
