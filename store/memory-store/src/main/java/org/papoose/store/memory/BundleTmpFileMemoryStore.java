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
class BundleTmpFileMemoryStore implements BundleStore {
    private static final String CLASS_NAME = BundleTmpFileMemoryStore.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    public static final String LOCATION_KEY = "location";
    public static final String AUTOSTART_KEY = "autostart";
    public static final String DATA_DIR = "data";
    private final File dataRoot;
    private final long bundleId;
    private final String location;
    private final Clock clock;
    private long lastModified;
    private AutostartSetting setting;
    private boolean uninstalled;

    BundleTmpFileMemoryStore(File bundleRoot, long bundleId, String location, Clock clock)
            throws BundleException {
        assert clock != null;
        assert bundleRoot != null;
        assert bundleId >= 0;
        assert location != null && location.trim().length() > 0;

        if (LOGGER.isLoggable(Level.FINEST)) {
            LOGGER.finest("Creating file store for id " + bundleId + " in " + bundleRoot);
        }

        this.dataRoot = new File(bundleRoot, DATA_DIR);
        this.bundleId = bundleId;
        this.location = location;
        this.clock = clock;
        this.lastModified = clock.millis();
        this.setting = AutostartSetting.STOPPED;

        if (!dataRoot.exists() && !dataRoot.mkdirs()) {
            throw new BundleException(
                    "Unable to create data directory for bundle id "
                            + bundleId
                            + " in "
                            + bundleRoot);
        }

        if (LOGGER.isLoggable(Level.CONFIG)) {
            LOGGER.config("Bundle id: " + bundleId);
            LOGGER.config("Location: " + location);
            LOGGER.config("Data root: " + dataRoot);
        }
    }

    public long getBundleId() {
        return bundleId;
    }

    public File getDataRoot() {
        return dataRoot;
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
