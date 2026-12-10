// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.spi.BootClasspathManager;


/**
 * The default boot classpath manager which does not support adding bundles to
 * the boot classpath.
 */
public class DefaultBootClasspathManager implements BootClasspathManager
{
    /**
     * {@inheritDoc}
     */
    public boolean isSupported()
    {
        return false;
    }

    /**
     * {@inheritDoc}
     */
    public void add(ArchiveStore archiveStore) throws PapooseException
    {
        throw new PapooseException("Not supported");
    }

    /**
     * {@inheritDoc}
     */
    public void remove(ArchiveStore archiveStore) throws PapooseException
    {
        throw new PapooseException("Not supported");
    }

    /**
     * {@inheritDoc}
     */
    public void markForRestart()
    {
        throw new UnsupportedOperationException("Not supported");
    }
}
