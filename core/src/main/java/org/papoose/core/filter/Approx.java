// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;


/**
 *
 */
class Approx extends CompareExpr
{
    private final ApproxAlgorithm algorithm;
    private transient volatile String string;

    public Approx(String attribute, String value, ApproxAlgorithm algorithm)
    {
        super(attribute, value);

        assert algorithm != null;

        this.algorithm = algorithm;
    }

    protected boolean testPair(Object object, Object value)
    {
        return algorithm.test(object, value);
    }

    protected Object getFalseObject()
    {
        return null;
    }

    public String toString()
    {
        if (string == null)
        {
            StringBuilder builder = new StringBuilder();

            builder.append('(');
            builder.append(attribute);
            builder.append("~=");
            builder.append(value);
            builder.append(')');

            string = builder.toString();
        }
        return string;
    }
}
