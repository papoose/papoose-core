// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.memory;

import org.osgi.framework.BundleException;
import org.papoose.core.AutostartSetting;
import org.papoose.core.spi.BundleStore;

import java.io.File;
import java.time.Clock;
import java.util.logging.Level;
import java.util.logging.Logger;

/** */
class BundleMemoryStore implements BundleStore {
    private static final String CLASS_NAME = BundleMemoryStore.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final long bundleId;
    private final String location;
    private final Clock clock;
    private long lastModified;
    private AutostartSetting setting;
    private boolean uninstalled;

    BundleMemoryStore(long bundleId, String location, Clock clock) throws BundleException {
        assert clock != null;
        assert bundleId >= 0;
        assert location != null && location.trim().length() > 0;

        this.bundleId = bundleId;
        this.location = location;
        this.clock = clock;
        this.lastModified = clock.millis();
        this.setting = AutostartSetting.STOPPED;

        if (LOGGER.isLoggable(Level.CONFIG)) {
            LOGGER.config("Bundle id: " + bundleId);
            LOGGER.config("Location: " + location);
        }
    }

    public long getBundleId() {
        return bundleId;
    }

    public File getDataRoot() {
        throw new UnsupportedOperationException(
                "Memory based bundle store does not support data roots");
    }

    public long getLastModified() {
        return lastModified;
    }

    public void markModified() {
        lastModified = clock.millis();
    }

    public String getLocation() {
        return location;
    }

    public AutostartSetting getAutostart() {
        return setting;
    }

    public void setAutoStart(AutostartSetting setting) {
        this.setting = setting;
    }

    public void markUninstalled() {
        uninstalled = true;
    }

    public boolean isUninstalled() {
        return uninstalled;
    }
}
