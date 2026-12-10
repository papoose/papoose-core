// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.osgi.framework;

import org.papoose.core.DefaultFilter;
import org.papoose.core.filter.Parser;


/**
 * The Papoose version of the OSGi {@code FrameworkUtil} class. It creates filters
 * with the Papoose filter parser.
 */
public class FrameworkUtil
{
    private FrameworkUtil() { }

    /**
     * Creates a filter from a filter string.
     *
     * @param filter the filter string
     * @return the filter
     * @throws InvalidSyntaxException if the filter string has a syntax error
     */
    public static Filter createFilter(String filter) throws InvalidSyntaxException
    {
        return new DefaultFilter(new Parser().parse(filter));
    }
}

