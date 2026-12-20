// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.memory;

import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.papoose.core.FatalError;
import org.papoose.core.Papoose;
import org.papoose.core.PapooseException;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.spi.BundleStore;
import org.papoose.core.spi.Store;
import org.papoose.core.util.FileUtils;
import org.papoose.core.util.ToStringCreator;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Instances of {@link TmpFileMemoryStore} are memory based file stores that allow bundle data roots
 * to be created on a temporary file system.
 *
 * <p>Bundle and archive stores are not expected to be persisted between framework instantiations.
 */
public class TmpFileMemoryStore implements Store {
    /** The key of the store version in the store properties file. */
    public static final String FILESTORE_VERSION_KEY = "org.papoose.store.tmpFileMemory.version";

    /** The store version that a new store writes to its properties file. */
    public static final String FILESTORE_VERSION = "1.0";

    private static final String CLASS_NAME = TmpFileMemoryStore.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private static final String PROPERTIES_FILE = "store.properties";
    private static final String GENERATION_KEY = "generation.";
    private static final String SYSTEM_DIR = "system";
    private static final String BUNDLES_DIR = "bundles";
    private final Properties properties = new Properties();
    private final File root;
    private final Clock clock;

    /**
     * Creates a store in the {@code papoose} subdirectory of a root directory. The store uses the
     * system UTC clock.
     *
     * @param root the directory that holds the store directory
     * @throws IllegalArgumentException if {@code root} is null
     * @throws FatalError if the store cannot create its directories, or cannot read or write its
     *     properties file
     */
    public TmpFileMemoryStore(File root) {
        this(root, Clock.systemUTC());
    }

    /**
     * Creates a store in the {@code papoose} subdirectory of a root directory.
     *
     * <p>The constructor creates the store directory and its {@code bundles} subdirectory if they
     * do not exist. If the store properties file exists, the constructor loads it. Otherwise the
     * constructor writes a new properties file that holds the store version.
     *
     * @param root the directory that holds the store directory
     * @param clock the clock that the store gives to each bundle store that it creates
     * @throws IllegalArgumentException if {@code root} or {@code clock} is null
     * @throws FatalError if the store cannot create its directories, or cannot read or write its
     *     properties file
     */
    public TmpFileMemoryStore(File root, Clock clock) {
        if (root == null) {
            throw new IllegalArgumentException("Root file for file store cannot be null");
        }
        if (clock == null) {
            throw new IllegalArgumentException("Clock cannot be null");
        }

        this.clock = clock;

        this.root = new File(root, "papoose");

        if (LOGGER.isLoggable(Level.CONFIG)) {
            LOGGER.config("root: " + this.root);
        }

        init();
    }

    /**
     * Returns the store directory.
     *
     * <p>The store directory is the {@code papoose} subdirectory of the root directory that the
     * constructor received.
     *
     * @return the store directory
     */
    public File getRoot() {
        return root;
    }

    @Override
    public void clear() throws PapooseException {
        File properties = new File(root, PROPERTIES_FILE);
        if (properties.exists()) {
            if (LOGGER.isLoggable(Level.FINE)) {
                LOGGER.fine(properties.toString() + " exists, will delete");
            }

            if (!properties.delete()) {
                PapooseException pe = new PapooseException("Unable to delete properties file");
                LOGGER.throwing(CLASS_NAME, "clear", pe);
                throw pe;
            }
        }

        File bundleRoot = FileUtils.buildPath(root, BUNDLES_DIR);
        if (bundleRoot.exists()) {
            if (LOGGER.isLoggable(Level.FINE)) {
                LOGGER.fine(bundleRoot.toString() + " exists, will delete");
            }

            if (!FileUtils.delete(bundleRoot)) {
                PapooseException pe = new PapooseException("Unable to delete bundles directory");
                LOGGER.throwing(CLASS_NAME, "clear", pe);
                throw pe;
            }
        }

        File systemRoot = FileUtils.buildPath(root, SYSTEM_DIR);
        if (systemRoot.exists()) {
            if (LOGGER.isLoggable(Level.FINE)) {
                LOGGER.fine(systemRoot.toString() + " exists, will delete");
            }

            if (!FileUtils.delete(systemRoot)) {
                PapooseException pe =
                        new PapooseException("Unable to delete system root directory");
                LOGGER.throwing(CLASS_NAME, "clear", pe);
                throw pe;
            }
        }

        init();
    }

    @Override
    public void start() throws PapooseException {}

    @Override
    public void stop() throws PapooseException {}

    @Override
    public synchronized List<BundleStore> loadBundleStores() throws PapooseException {
        List<BundleStore> result = Collections.emptyList();

        return result;
    }

    @Override
    public synchronized BundleStore obtainSystemBundleStore() throws BundleException {
        File bundleRoot = new File(root, SYSTEM_DIR);

        if (!bundleRoot.exists() && !bundleRoot.mkdirs()) {
            throw new FatalError("Unable to create bundle store location: " + bundleRoot);
        }

        BundleStore result =
                new BundleTmpFileMemoryStore(
                        bundleRoot, 0, Constants.SYSTEM_BUNDLE_LOCATION, clock);

        return result;
    }

    @Override
    public synchronized BundleStore allocateBundleStore(long bundleId, String location)
            throws BundleException {
        if (bundleId <= 0) {
            throw new BundleException("Invalid bundle id " + bundleId);
        }
        if (location == null) {
            throw new BundleException("Invalid location null");
        }

        File bundleRoot = FileUtils.buildPath(root, BUNDLES_DIR, bundleId);

        if (bundleRoot.exists()) {
            throw new BundleException("Bundle store location " + bundleRoot + " already exists");
        }
        if (!bundleRoot.mkdirs()) {
            throw new FatalError("Unable to create bundle store location: " + bundleRoot);
        }

        BundleStore result = new BundleTmpFileMemoryStore(bundleRoot, bundleId, location, clock);

        properties.setProperty(GENERATION_KEY + bundleId, "-1");

        save();

        return result;
    }

    @Override
    public synchronized void removeBundleStore(long bundleId) throws BundleException {
        File bundleRoot = FileUtils.buildPath(root, BUNDLES_DIR, bundleId);

        if (bundleRoot.exists()) {
            FileUtils.delete(bundleRoot);

            properties.remove(GENERATION_KEY + bundleId);

            save();
        } else {
            LOGGER.warning("Bundle root: " + bundleRoot + " never existed");
        }
    }

    @Override
    public synchronized ArchiveStore allocateArchiveStore(
            Papoose framework, long bundleId, InputStream inputStream) throws BundleException {
        String generationKey = GENERATION_KEY + bundleId;
        int generation;
        try {
            generation = Integer.parseInt(properties.getProperty(generationKey, "-1")) + 1;
        } catch (NumberFormatException nfe) {
            LOGGER.log(Level.SEVERE, "Unable to obtain last generation", nfe);
            throw new FatalError("Unable to obtain last generation", nfe);
        }

        properties.setProperty(generationKey, Integer.toString(generation));

        ArchiveMemoryStore result;
        try {
            result = new ArchiveMemoryStore(framework, bundleId, generation, inputStream);
        } catch (BundleException | RuntimeException e) {
            properties.setProperty(generationKey, Integer.toString(generation - 1));
            throw e;
        }

        return result;
    }

    @Override
    public synchronized void removeArchiveStore(long bundleId, int generation)
            throws BundleException {
        String generationKey = GENERATION_KEY + bundleId;
        String last = properties.getProperty(generationKey);
        if (last == null) {
            throw new BundleException("Bundle does not exist under id " + bundleId);
        }

        if (generation == Integer.parseInt(last)) {
            properties.setProperty(generationKey, Integer.toString(generation - 1));

            save();
        }
    }

    @Override
    public synchronized ArchiveStore loadArchiveStore(Papoose framework, long bundleId)
            throws BundleException {
        throw new UnsupportedOperationException(
                "Memory based store does not support loading persisted archive");
    }

    private void init() {
        if (!this.root.exists()) {
            if (!root.mkdirs()) {
                throw new FatalError("Unable to create non-existant root: " + root);
            }
        }

        File propertiesFile = new File(root, PROPERTIES_FILE);
        if (propertiesFile.exists()) {
            load();
        } else {
            properties.put(FILESTORE_VERSION_KEY, FILESTORE_VERSION);
            save();
        }

        File bundlesRoot = new File(root, BUNDLES_DIR);
        if (!bundlesRoot.exists() && !bundlesRoot.mkdirs()) {
            throw new FatalError("Unable to create bundles root: " + bundlesRoot);
        }
    }

    private void load() {
        try (FileInputStream in = new FileInputStream(new File(this.root, PROPERTIES_FILE))) {
            properties.load(in);
        } catch (IOException ioe) {
            LOGGER.log(Level.SEVERE, "Unable to load bundle store state", ioe);
            throw new FatalError("Unable to save bundle store state", ioe);
        }
    }

    private void save() {
        try (FileOutputStream out = new FileOutputStream(new File(root, PROPERTIES_FILE))) {
            properties.store(out, " bundle store state");
        } catch (IOException ioe) {
            LOGGER.log(Level.SEVERE, "Unable to save bundle store state", ioe);
            throw new FatalError("Unable to save bundle store state", ioe);
        }
    }

    @Override
    public String toString() {
        ToStringCreator creator = new ToStringCreator(this);

        creator.append("root", root);
        creator.append("properties", properties);

        return creator.toString();
    }
}
