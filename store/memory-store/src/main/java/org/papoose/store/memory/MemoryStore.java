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
import org.papoose.core.util.ToStringCreator;

import java.io.InputStream;
import java.time.Clock;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A {@link Store} that keeps its data in memory.
 *
 * <p>The {@link #loadBundleStores()} method always returns an empty list.
 */
public class MemoryStore implements Store {
    private static final String CLASS_NAME = MemoryStore.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private static final String GENERATION_KEY = "generation.";
    private final Properties properties = new Properties();
    private final Clock clock;

    /** Creates a memory store that uses the system UTC clock. */
    public MemoryStore() {
        this(Clock.systemUTC());
    }

    /**
     * Creates a memory store.
     *
     * @param clock the clock that the store gives to each bundle store that it creates
     * @throws IllegalArgumentException if {@code clock} is null
     */
    public MemoryStore(Clock clock) {
        if (clock == null) {
            throw new IllegalArgumentException("Clock cannot be null");
        }

        this.clock = clock;
    }

    @Override
    public void clear() throws PapooseException {
        properties.clear();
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
        BundleMemoryStore result =
                new BundleMemoryStore(0, Constants.SYSTEM_BUNDLE_LOCATION, clock);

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
        if (properties.containsKey(GENERATION_KEY + bundleId)) {
            throw new BundleException("Bundle already exists with id " + bundleId);
        }

        properties.setProperty(GENERATION_KEY + bundleId, "-1");

        BundleMemoryStore result = new BundleMemoryStore(bundleId, location, clock);

        return result;
    }

    @Override
    public synchronized void removeBundleStore(long bundleId) throws BundleException {
        properties.remove(GENERATION_KEY + bundleId);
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
        }
    }

    @Override
    public synchronized ArchiveStore loadArchiveStore(Papoose framework, long bundleId)
            throws BundleException {
        throw new UnsupportedOperationException(
                "Memory based store does not support loading persisted archive");
    }

    @Override
    public String toString() {
        ToStringCreator creator = new ToStringCreator(this);

        creator.append("properties", properties);

        return creator.toString();
    }
}
