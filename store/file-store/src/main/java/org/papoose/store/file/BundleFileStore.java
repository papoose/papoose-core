// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

import org.osgi.framework.BundleException;
import org.papoose.core.AutostartSetting;
import org.papoose.core.FatalError;
import org.papoose.core.spi.BundleStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.Clock;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

/** */
class BundleFileStore implements BundleStore {
    private static final String CLASS_NAME = BundleFileStore.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    public static final String LOCATION_KEY = "location";
    public static final String AUTOSTART_KEY = "autostart";
    public static final String UNINSTALLED_KEY = "uninstalled";
    public static final String DATA_DIR = "data";
    private final File bundleRoot;
    private final File dataRoot;
    private final long bundleId;
    private final String location;
    private final Clock clock;
    private long lastModified;
    private AutostartSetting setting;
    private boolean uninstalled;

    BundleFileStore(File bundleRoot, long bundleId, String location, Clock clock)
            throws BundleException {
        assert clock != null;
        assert bundleRoot != null;
        assert bundleId >= 0;
        assert location != null && location.trim().length() > 0;

        if (LOGGER.isLoggable(Level.FINEST)) {
            LOGGER.finest("Creating file store for id " + bundleId + " in " + bundleRoot);
        }

        this.bundleRoot = bundleRoot;
        this.dataRoot = new File(bundleRoot, DATA_DIR);
        this.bundleId = bundleId;
        this.clock = clock;
        this.location = location;
        this.lastModified = clock.millis();
        this.setting = AutostartSetting.STOPPED;

        if (!dataRoot.exists() && !dataRoot.mkdirs()) {
            throw new BundleException(
                    "Unable to create data directory for bundle id "
                            + bundleId
                            + " in "
                            + bundleRoot);
        }

        try {
            save();
        } catch (IOException ioe) {
            throw new BundleException("Unable to save bundle properties", ioe);
        }

        if (LOGGER.isLoggable(Level.CONFIG)) {
            LOGGER.config("Bundle id: " + bundleId);
            LOGGER.config("Location: " + location);
            LOGGER.config("Data root: " + dataRoot);
        }
    }

    BundleFileStore(File bundleRoot, long bundleId, Clock clock) throws BundleException {
        assert clock != null;
        assert bundleRoot != null;
        assert bundleId >= 0;

        if (LOGGER.isLoggable(Level.FINEST)) {
            LOGGER.finest("Loading file store for id " + bundleId + " in " + bundleRoot);
        }

        this.bundleRoot = bundleRoot;
        this.dataRoot = new File(bundleRoot, DATA_DIR);
        this.bundleId = bundleId;
        this.clock = clock;

        if (!dataRoot.exists()) {
            throw new BundleException(
                    "Data directory does not exist for bundle id "
                            + bundleId
                            + " in "
                            + bundleRoot);
        }

        try {
            Properties properties = load();
            this.location = properties.getProperty(LOCATION_KEY);
            this.lastModified = clock.millis();
            this.setting = AutostartSetting.valueOf(properties.getProperty(AUTOSTART_KEY));
            this.uninstalled = Boolean.parseBoolean(properties.getProperty(UNINSTALLED_KEY));
        } catch (IOException ioe) {
            throw new BundleException("Unable to load bundle properties", ioe);
        } catch (IllegalArgumentException iae) {
            throw new BundleException("Unable to load bundle properties", iae);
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

        try {
            save();
        } catch (IOException ioe) {
            LOGGER.log(Level.SEVERE, "Unable to save settings", ioe);
            throw new FatalError("Unable to save settings", ioe);
        }
    }

    public void markUninstalled() {
        uninstalled = true;

        try {
            save();
        } catch (IOException ioe) {
            LOGGER.log(Level.SEVERE, "Unable to save uninstalled mark", ioe);
            throw new FatalError("Unable to save uninstalled mark", ioe);
        }
    }

    public boolean isUninstalled() {
        return uninstalled;
    }

    @Override
    public String toString() {
        return "[" + bundleId + ", " + location + ", " + bundleRoot + "]";
    }

    private void save() throws IOException {
        Properties properties = new Properties();
        properties.setProperty(LOCATION_KEY, location);
        properties.setProperty(AUTOSTART_KEY, setting.toString());
        properties.setProperty(UNINSTALLED_KEY, Boolean.toString(uninstalled));
        try (FileOutputStream out =
                new FileOutputStream(new File(bundleRoot, "bundle.properties"))) {
            properties.store(out, " bundle id: " + bundleId + " location: " + location);
        }
    }

    private Properties load() throws IOException {
        Properties properties = new Properties();
        try (FileInputStream in = new FileInputStream(new File(bundleRoot, "bundle.properties"))) {
            properties.load(in);
        }
        return properties;
    }
}
