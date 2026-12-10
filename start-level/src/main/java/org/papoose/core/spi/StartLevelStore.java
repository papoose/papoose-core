// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import org.osgi.framework.Bundle;

import org.papoose.core.Papoose;

/**
 * A store for the start level of each bundle and for the initial bundle
 * start level.
 */
public interface StartLevelStore
{
    /**
     * Starts the store for a framework.
     *
     * @param framework the framework that uses the store
     */
    void start(Papoose framework);

    /**
     * Stops the store.
     */
    void stop();

    /**
     * Returns the start level of a bundle.
     *
     * @param bundle the bundle
     * @return the start level of the bundle
     */
    int getBundleStartLevel(Bundle bundle);

    /**
     * Sets the start level of a bundle.
     *
     * @param bundle           the bundle
     * @param bundleStartLevel the new start level of the bundle
     */
    void setBundleStartLevel(Bundle bundle, int bundleStartLevel);

    /**
     * Removes the start level of a bundle from the store.
     *
     * @param bundle the bundle
     */
    void clearBundleStartLevel(Bundle bundle);

    /**
     * Returns the initial bundle start level.
     *
     * @return the initial bundle start level
     */
    int getInitialBundleStartLevel();

    /**
     * Sets the initial bundle start level.
     *
     * @param initialBundleStartLevel the new initial bundle start level
     */
    void setInitialBundleStartLevel(int initialBundleStartLevel);
}
