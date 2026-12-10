// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Filter;
import org.osgi.framework.InvalidSyntaxException;

import org.papoose.core.filter.Parser;

/**
 *
 */
public class FrameworkUtil
{
    private static Parser parser = new Parser();

    public static Parser getParser()
    {
        return parser;
    }

    public static void setParser(Parser parser)
    {
        FrameworkUtil.parser = parser;
    }

    public static Filter createFilter(String filter) throws InvalidSyntaxException
    {
        return new DefaultFilter(parser.parse(filter));
    }

    private FrameworkUtil() {}
}
