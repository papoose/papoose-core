// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Filter;
import org.osgi.framework.InvalidSyntaxException;

import org.papoose.core.filter.Parser;

/**
 * Static methods that create filters with a shared filter parser.
 */
public class FrameworkUtil
{
    private static Parser parser = new Parser();

    /**
     * Returns the filter parser that {@link #createFilter(String)} uses.
     *
     * @return the filter parser
     */
    public static Parser getParser()
    {
        return parser;
    }

    /**
     * Sets the filter parser that {@link #createFilter(String)} uses.
     *
     * @param parser the filter parser
     */
    public static void setParser(Parser parser)
    {
        FrameworkUtil.parser = parser;
    }

    /**
     * Creates a filter from the given filter string.
     *
     * @param filter the filter string
     * @return a {@link DefaultFilter} for the parsed filter expression
     * @throws InvalidSyntaxException if the parser cannot parse the filter string
     */
    public static Filter createFilter(String filter) throws InvalidSyntaxException
    {
        return new DefaultFilter(parser.parse(filter));
    }

    private FrameworkUtil() {}
}
