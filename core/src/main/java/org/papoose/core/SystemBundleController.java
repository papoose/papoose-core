// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.io.InputStream;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.osgi.framework.BundleException;
import org.osgi.framework.Version;
import org.papoose.core.spi.BundleStore;


/**
 *
 */
class SystemBundleController extends BundleController
{
    private final static String CLASS_NAME = SystemBundleController.class.getName();
    private final static Logger LOGGER = Logger.getLogger(CLASS_NAME);

    SystemBundleController(Papoose framework, BundleStore bundleStore, Version version) throws BundleException
    {
        super(framework, bundleStore);

        SystemArchiveStore archiveStore = new SystemArchiveStore(framework, version);

        BundleGeneration bundleGeneration = new BundleGeneration(this, archiveStore);

        getGenerations().put(0, bundleGeneration);
        setCurrentGeneration(bundleGeneration);

        bundleGeneration.setState(RESOLVED);

        if (LOGGER.isLoggable(Level.CONFIG))
        {
            LOGGER.config("framework: " + framework);
            LOGGER.config("bundleStore: " + bundleStore);
            LOGGER.config("version: " + version);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int getState()
    {
        return getFramework().getState();
    }

    /**
     * Does nothing because the system bundle is already started.
     *
     * @throws BundleException if there was an error
     */
    public void start() throws BundleException
    {
        try
        {
            getFramework().start();
        }
        catch (PapooseException pe)
        {
            throw new BundleException("Unable to start framework", pe);
        }
    }

    /**
     * Does nothing because the system bundle is already started.
     *
     * @param options options usually used to control startup behavior
     * @throws BundleException if there was an error
     */
    public void start(int options) throws BundleException
    {
        start();
    }

    public void stop() throws BundleException
    {
        try
        {
            getFramework().stop();
        }
        catch (PapooseException pe)
        {
            throw new BundleException("Unable to stop framework", pe);
        }
    }

    public void stop(final int options) throws BundleException
    {
        stop();
    }

    public void uninstall() throws BundleException
    {
        BundleException be = new BundleException("System bundle cannot be uninstalled");

        LOGGER.throwing(CLASS_NAME, "uninstall", be);

        throw be;
    }

    public void update(InputStream inputStream) throws BundleException
    {
        update();
    }

    public void update() throws BundleException
    {
        try
        {
            getFramework().update();
        }
        catch (PapooseException pe)
        {
            throw new BundleException("Unable to update framework", pe);
        }
    }
}
