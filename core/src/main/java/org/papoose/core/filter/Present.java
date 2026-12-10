// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import java.util.Dictionary;


/**
 *
 */
class Present implements Expr
{
    private transient volatile String string;

    private final String attribute;

    public Present(String attribute)
    {
        assert attribute != null;

        this.attribute = attribute;
    }

    public boolean match(Dictionary<String, Object> dictionary)
    {
        return dictionary.get(attribute) != null;
    }

    public String toString()
    {
        if (string == null)
        {
            StringBuilder builder = new StringBuilder();

            builder.append('(');
            builder.append(attribute);
            builder.append("=*)");

            string = builder.toString();
        }
        return string;
    }
}
