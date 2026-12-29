// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A {@link Store} that keeps bundle stores and archive stores in a directory of the file system.
 *
 * <p>The store directory must be a trusted location. Give write access only to trusted users and
 * processes. The store does not detect all changes that a different process makes to its files. For
 * a signed bundle, these two items have no check after the signer check:
 *
 * <ul>
 *   <li>A native library file in the temporary directory of the archive store.
 *   <li>The stream of the whole bundle archive.
 * </ul>
 */
public class FileStore implements Store {
    /** The key of the store version in the store properties file. */
    public static final String FILESTORE_VERSION_KEY = "org.papoose.store.file.version";

    /** The store version that a new store writes to its properties file. */
    public static final String FILESTORE_VERSION = "1.0";

    private static final String CLASS_NAME = FileStore.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private static final String PROPERTIES_FILE = "store.properties";
    private static final String GENERATION_KEY = "generation.";
    private static final String SYSTEM_DIR = "system";
    private static final String BUNDLES_DIR = "bundles";
    private static final String GENERATIONS_DIR = "generations";
    private final Properties properties = new Properties();
    private final File root;
    private final Clock clock;
    private volatile boolean initFailed;

    /**
     * Creates a store in the {@code papoose} subdirectory of a root directory. The store uses the
     * system UTC clock.
     *
     * @param root the directory that holds the store directory
     * @throws IllegalArgumentException if {@code root} is null
     * @throws FatalError if the store cannot read or write its properties file
     * @see #FileStore(File, Clock)
     */
    public FileStore(File root) {
        this(root, Clock.systemUTC());
    }

    /**
     * Creates a store in the {@code papoose} subdirectory of a root directory.
     *
     * <p>The constructor creates the store directory and its {@code bundles} subdirectory if they
     * do not exist. If the store properties file exists, the constructor loads it. Otherwise the
     * constructor writes a new properties file that holds the store version.
     *
     * <p>If a directory exists and is not a directory, or if the store cannot create a directory,
     * the constructor keeps the failure. Then {@link #start()} and {@link #clear()} try again and
     * throw a {@link PapooseException} if they fail.
     *
     * @param root the directory that holds the store directory
     * @param clock the clock that the store gives to each bundle store that it creates
     * @throws IllegalArgumentException if {@code root} or {@code clock} is null
     * @throws FatalError if the store cannot read or write its properties file
     */
    public FileStore(File root, Clock clock) {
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

        try {
            init();
        } catch (PapooseException pe) {
            LOGGER.log(Level.WARNING, "Unable to create the store directories", pe);
            initFailed = true;
        }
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
        initFailed = false;
    }

    /**
     * Starts the store. If the constructor could not create the store directories, this method
     * tries again.
     *
     * @throws PapooseException if a store directory exists and is not a directory, or if the store
     *     cannot create it
     */
    @Override
    public void start() throws PapooseException {
        if (initFailed) {
            init();
            initFailed = false;
        }
    }

    @Override
    public void stop() throws PapooseException {}

    @Override
    public synchronized List<BundleStore> loadBundleStores() throws PapooseException {
        File bundlesRoot = new File(root, BUNDLES_DIR);
        List<BundleStore> result = new ArrayList<>();

        String[] bundleIds = bundlesRoot.list();
        if (bundleIds == null) {
            throw new FatalError("Unable to list the bundle stores in " + bundlesRoot);
        }

        for (String bundleId : bundleIds) {
            if (LOGGER.isLoggable(Level.FINEST)) {
                LOGGER.finest("Loading bundle id " + bundleId);
            }

            try {
                result.add(
                        new BundleFileStore(
                                new File(bundlesRoot, bundleId), Long.parseLong(bundleId), clock));
            } catch (BundleException be) {
                LOGGER.log(
                        Level.WARNING,
                        "Unable to add non-caching bundle file store for bundle id " + bundleId,
                        be);
            } catch (NumberFormatException nfe) {
                LOGGER.log(
                        Level.SEVERE,
                        "Unable to add non-caching bundle file store for bundle id " + bundleId,
                        nfe);
                throw new FatalError(
                        "Unable to add non-caching bundle file store for bundle id " + bundleId);
            }
        }

        return result;
    }

    @Override
    public synchronized BundleStore obtainSystemBundleStore() throws BundleException {
        File bundleRoot = new File(root, SYSTEM_DIR);

        if (!bundleRoot.exists() && !bundleRoot.mkdirs()) {
            throw new FatalError("Unable to create bundle store location: " + bundleRoot);
        }

        BundleFileStore result =
                new BundleFileStore(bundleRoot, 0, Constants.SYSTEM_BUNDLE_LOCATION, clock);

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

        BundleFileStore result = new BundleFileStore(bundleRoot, bundleId, location, clock);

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
        ArchiveFileStore result;
        String generationKey = GENERATION_KEY + bundleId;
        int generation;
        try {
            generation = Integer.parseInt(properties.getProperty(generationKey, "-1")) + 1;
        } catch (NumberFormatException nfe) {
            LOGGER.log(Level.SEVERE, "Unable to obtain last generation", nfe);
            throw new FatalError("Unable to obtain last generation", nfe);
        }

        properties.setProperty(generationKey, Integer.toString(generation));

        File archiveRoot =
                FileUtils.buildPath(root, BUNDLES_DIR, bundleId, GENERATIONS_DIR, generation);

        if (archiveRoot.exists()) {
            throw new FatalError("Archive store location " + archiveRoot + " already exists");
        }
        if (!archiveRoot.mkdirs()) {
            throw new FatalError("Unable to create archive store location: " + archiveRoot);
        }

        try {
            result =
                    new ArchiveFileStore(framework, bundleId, generation, archiveRoot, inputStream);
        } catch (BundleException | RuntimeException e) {
            FileUtils.delete(archiveRoot);
            properties.setProperty(generationKey, Integer.toString(generation - 1));
            throw e;
        }

        save();

        return result;
    }

    @Override
    public synchronized void removeArchiveStore(long bundleId, int generation)
            throws BundleException {
        File archivesRoot = FileUtils.buildPath(root, BUNDLES_DIR, bundleId, GENERATIONS_DIR);
        File archiveRoot = new File(archivesRoot, Integer.toString(generation));

        if (!archiveRoot.exists()) {
            throw new BundleException("Archive store location " + archiveRoot + " does not exist");
        }
        if (!FileUtils.delete(archiveRoot)) {
            throw new BundleException("Unable to delete archive store location " + archiveRoot);
        }

        int newest = -1;
        String[] list = archivesRoot.list();
        if (list != null) {
            for (String name : list) {
                try {
                    newest = Math.max(newest, Integer.parseInt(name));
                } catch (NumberFormatException nfe) {
                    LOGGER.log(Level.SEVERE, "Unable to parse generation id " + name, nfe);
                    throw new FatalError("Unable to parse generation id " + name, nfe);
                }
            }
        }

        properties.setProperty(GENERATION_KEY + bundleId, Integer.toString(newest));

        save();
    }

    @Override
    public synchronized ArchiveStore loadArchiveStore(Papoose framework, long bundleId)
            throws BundleException {
        File archivesRoot = FileUtils.buildPath(root, BUNDLES_DIR, bundleId, GENERATIONS_DIR);

        SortedSet<Integer> generations = new TreeSet<>();

        String[] list = archivesRoot.list();

        if (list == null) {
            throw new BundleException("Bundle does not exist under id " + bundleId);
        }

        for (String generation : list) {
            try {
                generations.add(Integer.parseInt(generation));
            } catch (NumberFormatException nfe) {
                LOGGER.log(Level.SEVERE, "Unable to parse generation id " + generation, nfe);
                throw new FatalError("Unable to parse generation id " + generation, nfe);
            }
        }

        ArchiveStore result = null;
        if (!generations.isEmpty()) {
            int current = generations.last();

            if (current != Integer.parseInt(properties.getProperty(GENERATION_KEY + bundleId))) {
                throw new FatalError("Generation store inconsistent with bundle store");
            }

            generations.remove(current);

            for (Integer generation : generations) {
                FileUtils.delete(new File(archivesRoot, Integer.toString(generation)));
            }

            result =
                    new ArchiveFileStore(
                            framework,
                            bundleId,
                            current,
                            new File(archivesRoot, Integer.toString(current)));
        }

        return result;
    }

    private void init() throws PapooseException {
        createDirectory(root);

        File propertiesFile = new File(root, PROPERTIES_FILE);
        if (propertiesFile.exists()) {
            load();
        } else {
            properties.put(FILESTORE_VERSION_KEY, FILESTORE_VERSION);
            save();
        }

        File bundlesRoot = new File(root, BUNDLES_DIR);
        createDirectory(bundlesRoot);
    }

    private static void createDirectory(File directory) throws PapooseException {
        if (directory.exists()) {
            if (!directory.isDirectory()) {
                throw new PapooseException(directory + " exists and is not a directory");
            }
        } else if (!directory.mkdirs()) {
            throw new PapooseException("Unable to create directory " + directory);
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
        try (FileOutputStream out = new FileOutputStream(new File(this.root, PROPERTIES_FILE))) {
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
