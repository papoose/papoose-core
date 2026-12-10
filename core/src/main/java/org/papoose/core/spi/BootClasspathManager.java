// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import org.papoose.core.PapooseException;

/**
 * Maps a bundle location string to an <code>InputStream</code> which is used
 * to load a bundle.
 *
 * <p>A custom location mapper can be designated by passing one in the properties
 * object of the <code>Papoose</code> constructor.  Use the key
 * <code>org.papoose.core.framework.spi.BootClasspathManager</code>.
 *
 * <p>Note to implementers: Do not assume that archive store that was passed to
 * <code>add()</code> is the same instance that is passed to
 * <code>remove()</code>.
 *
 * @see org.papoose.core.DefaultBootClasspathManager
 * @see org.papoose.core.Papoose
 */
public interface BootClasspathManager
{
    /**
     * The framework property key for the boot classpath manager. The framework
     * reads the boot classpath manager from the property with this key.
     */
    public static final String BOOT_CLASSPATH_MANAGER = BootClasspathManager.class.getName();

    /**
     * Obtain the boot classpath manager's capabilities, i.e. if it supports
     * boot classpath management.
     *
     * @return true if boot classpath management is supported, false otherwise
     */
    boolean isSupported();

    /**
     * Add an archive store to the boot classpath.  This archive store will
     * not be available on boot classpath until after the JVM that the
     * framework is on restarts.  Call <code>markForRestart</code> to request
     * that the manager restart the JVM when the Papoose framework shuts down.
     *
     * @param archiveStore the archive store to add to the boot classpath
     * @throws PapooseException if the archive cannot be added to the boot classpath
     * @see #markForRestart
     */
    void add(ArchiveStore archiveStore) throws PapooseException;

    /**
     * Remove an archive store from the boot classpath.  This archive store
     * will remain on the boot classpath, if it was previously available, until
     * after the JVM that the framework is on restarts.  Call
     * <code>markForRestart</code> to request that the manager restart the JVM
     * when the Papoose framework shuts down.
     *
     * @param archiveStore the archive store to be removed from the boot classpath
     * @throws PapooseException if the archive cannot be removed from the boot classpath
     */
    void remove(ArchiveStore archiveStore) throws PapooseException;

    /**
     * Request that the boot classpath manager restarts the JVM when the
     * Papoose framework shuts down.
     */
    void markForRestart();
}
