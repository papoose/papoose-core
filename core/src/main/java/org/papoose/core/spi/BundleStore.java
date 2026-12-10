// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import java.io.File;

import org.papoose.core.AutostartSetting;


/**
 * The stored state of one installed bundle. This state is the bundle
 * identifier, the location, the data directory, the last-modified time and the
 * autostart setting.
 *
 * <p>A {@link Store} creates and removes bundle stores.
 */
public interface BundleStore
{
    /**
     * Returns the identifier of the bundle. The system bundle has the
     * identifier 0.
     *
     * @return the bundle identifier
     */
    long getBundleId();

    /**
     * Returns the location that the framework installed the bundle from.
     *
     * @return the location string of the bundle
     */
    String getLocation();

    /**
     * Returns the data directory of the bundle. The bundle context resolves
     * the names of bundle data files in this directory.
     *
     * @return the data directory
     */
    File getDataRoot();

    /**
     * Returns the time of the last change to the bundle, in milliseconds.
     *
     * @return the last-modified time in milliseconds
     */
    long getLastModified();

    /**
     * Sets the last-modified time to the current time. The bundle manager
     * calls this method after it installs or loads the bundle.
     */
    void markModified();

    /**
     * Returns the autostart setting of the bundle.
     *
     * @return the autostart setting
     */
    AutostartSetting getAutostart();

    /**
     * Sets the autostart setting of the bundle.
     *
     * @param setting the new autostart setting
     */
    void setAutoStart(AutostartSetting setting);
}
