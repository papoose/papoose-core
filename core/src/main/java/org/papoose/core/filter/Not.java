// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import java.util.Dictionary;



/**
 *
 */
class Not implements Expr
{
    private final Expr expression;
    private transient volatile String string;

    public Not(Expr expression)
    {
        assert expression != null;

        this.expression = expression;
    }

    public boolean match(Dictionary<String, Object> dictionary)
    {
        return !expression.match(dictionary);
    }

    public String toString()
    {
        if (string == null)
        {
            StringBuilder builder = new StringBuilder();

            builder.append("(!");
            builder.append(expression.toString());
            builder.append(')');

            string = builder.toString();
        }
        return string;
    }
}
