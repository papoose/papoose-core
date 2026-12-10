// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.osgi.framework;

import org.papoose.core.DefaultFilter;
import org.papoose.core.filter.Parser;


/**
 *
 */
public class FrameworkUtil
{
    private FrameworkUtil() { }

    public static Filter createFilter(String filter) throws InvalidSyntaxException
    {
        return new DefaultFilter(new Parser().parse(filter));
    }
}

