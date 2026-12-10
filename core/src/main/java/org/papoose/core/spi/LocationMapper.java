// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import java.io.InputStream;

import org.papoose.core.PapooseException;


/**
 * Maps a bundle location string to an <code>InputStream</code> which is used
 * to load a bundle.
 * <p/>
 * A custom location mapper can be designated by passing one in the properties
 * object of the <code>Papoose</code> constructor.  Use the key
 * <code>org.papoose.core.framework.spi.LocationMapper</code>.
 *
 * @see org.papoose.core.DefaultLocationMapper
 * @see org.papoose.core.Papoose
 */
public interface LocationMapper
{
    /**
     * The key to use when passing in a custom location mapper to the Papoose
     * constructor.
     */
    public final static String LOCATION_MANAGER = LocationMapper.class.getName();

    /**
     * Map the bundle location to an input stream.
     *
     * @param location the location string for a bundle
     * @return an input stream that corresponds to the location string
     * @throws PapooseException if an error occurs during mapping
     */
    InputStream mapLocationString(String location) throws PapooseException;
}
