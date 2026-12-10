// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import java.io.InputStream;
import java.util.List;

import org.osgi.framework.BundleException;

import org.papoose.core.Papoose;
import org.papoose.core.PapooseException;


/**
 *
 */
public interface Store
{
    /**
     * Clear the space for use by the store.  When pointing a store at a new
     * space it is usually a good practice to clear the space before using it
     * for the first time.
     * <p/>
     * This method will perform what ever steps that are needed to ensure the safe
     * use of the space by this store.
     *
     * @throws PapooseException if an error occurs while clearing this space
     */
    void clear() throws PapooseException;

    /**
     * Notifies the store to start.  This method should only be called once
     * before {@link #stop} is called but should do no harm if it gets called
     * more than that.
     *
     * @throws PapooseException if an error occurs starting
     */
    void start() throws PapooseException;

    /**
     * Notifies the store to stop.  This method should only be called once
     * after {@link #start} is called but should do no harm if it gets called
     * more than that.
     *
     * @throws PapooseException if an error occurs stopping
     */
    void stop() throws PapooseException;

    List<BundleStore> loadBundleStores() throws PapooseException;

    BundleStore obtainSystemBundleStore() throws BundleException;

    BundleStore allocateBundleStore(long bundleId, String location) throws BundleException;

    void removeBundleStore(long bundleId) throws BundleException;

    ArchiveStore allocateArchiveStore(Papoose framework, long bundleId, InputStream inputStream) throws BundleException;

    ArchiveStore loadArchiveStore(Papoose framework, long bundleId) throws BundleException;
}
