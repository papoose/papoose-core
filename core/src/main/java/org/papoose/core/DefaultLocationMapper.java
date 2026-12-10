// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URL;

import org.papoose.core.spi.LocationMapper;


/**
 * The default bundle location mapper that treats bundle locations as URLs.
 */
public class DefaultLocationMapper implements LocationMapper
{
    /**
     * Map the bundle location to a URL connection's input stream.  This mapper
     * assumes that the bundle location is a valid URL.
     *
     * @param location the location string for a bundle in the form of a URL
     * @return URL connection's input stream
     * @throws PapooseException if an error occurs during mapping
     */
    public InputStream mapLocationString(String location) throws PapooseException
    {
        try
        {
            return new URL(location).openStream();
        }
        catch (MalformedURLException mue)
        {
            throw new PapooseException(mue);
        }
        catch (IOException ioe)
        {
            throw new PapooseException(ioe);
        }
    }
}
