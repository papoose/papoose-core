// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import org.osgi.framework.BundleException;
import org.papoose.core.Papoose;
import org.papoose.core.PapooseException;

import java.io.InputStream;
import java.util.List;

/**
 * The storage of a framework for its bundle stores and archive stores.
 *
 * <p>The framework starts the store before it installs the system bundle and loads the installed
 * bundles. {@link Papoose#destroy()} stops the store.
 */
public interface Store {
    /**
     * Clear the space for use by the store. When pointing a store at a new space it is usually a
     * good practice to clear the space before using it for the first time.
     *
     * <p>This method will perform whatever steps that are needed to ensure the safe use of the
     * space by this store.
     *
     * @throws PapooseException if an error occurs while clearing this space
     */
    void clear() throws PapooseException;

    /**
     * Notifies the store to start. This method should only be called once before {@link #stop} is
     * called but should do no harm if it gets called more than that.
     *
     * @throws PapooseException if an error occurs starting
     */
    void start() throws PapooseException;

    /**
     * Notifies the store to stop. This method should only be called once after {@link #start} is
     * called but should do no harm if it gets called more than that.
     *
     * @throws PapooseException if an error occurs stopping
     */
    void stop() throws PapooseException;

    /**
     * Loads the bundle stores that this store holds. The bundle manager calls this method when the
     * framework starts, and loads one bundle for each bundle store in the list.
     *
     * @return the bundle stores of the installed bundles
     * @throws PapooseException if the store cannot load the bundle stores
     */
    List<BundleStore> loadBundleStores() throws PapooseException;

    /**
     * Returns the bundle store of the system bundle. The system bundle store has the bundle
     * identifier 0.
     *
     * @return the bundle store of the system bundle
     * @throws BundleException if the store cannot supply the system bundle store
     */
    BundleStore obtainSystemBundleStore() throws BundleException;

    /**
     * Creates the bundle store for a bundle that the framework installs. The bundle manager calls
     * {@link #removeBundleStore} if the installation fails after this call.
     *
     * @param bundleId the identifier of the new bundle
     * @param location the location that the framework installs the bundle from
     * @return the new bundle store
     * @throws BundleException if the store cannot create a bundle store for the identifier
     */
    BundleStore allocateBundleStore(long bundleId, String location) throws BundleException;

    /**
     * Removes the bundle store of a bundle. The bundle manager calls this method when it uninstalls
     * a bundle, or when the installation of a bundle fails.
     *
     * @param bundleId the identifier of the bundle
     * @throws BundleException if the store cannot remove the bundle store
     */
    void removeBundleStore(long bundleId) throws BundleException;

    /**
     * Creates a new archive store for a bundle from the content of an input stream. The new archive
     * store has the next generation number of the bundle.
     *
     * @param framework the framework that owns the bundle
     * @param bundleId the identifier of the bundle
     * @param inputStream the stream that supplies the bundle archive
     * @return the new archive store
     * @throws BundleException if the store cannot create the archive store, or if the archive is
     *     not a valid bundle
     */
    ArchiveStore allocateArchiveStore(Papoose framework, long bundleId, InputStream inputStream)
            throws BundleException;

    /**
     * Removes the archive store of one generation of a bundle. The bundle manager calls this method
     * when a bundle update fails after {@link #allocateArchiveStore}, and when it removes an old
     * generation of an updated bundle. The caller closes the archive store first. After this call,
     * {@link #loadArchiveStore} loads the newest generation that remains, and {@link
     * #allocateArchiveStore} gives the number after the newest generation that remains.
     *
     * @param bundleId the identifier of the bundle
     * @param generation the generation number of the archive store
     * @throws BundleException if the store cannot remove the archive store
     */
    void removeArchiveStore(long bundleId, int generation) throws BundleException;

    /**
     * Loads the archive store of the current generation of a bundle. The bundle manager calls this
     * method for each bundle that it loads when the framework starts.
     *
     * @param framework the framework that owns the bundle
     * @param bundleId the identifier of the bundle
     * @return the archive store of the current generation
     * @throws BundleException if the store cannot load the archive store
     */
    ArchiveStore loadArchiveStore(Papoose framework, long bundleId) throws BundleException;
}
