// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

/** */
class Approx extends CompareExpr {
    private final ApproxAlgorithm algorithm;
    private transient volatile String string;

    Approx(String attribute, String value, ApproxAlgorithm algorithm) {
        super(attribute, value);

        assert algorithm != null;

        this.algorithm = algorithm;
    }

    protected boolean testPair(Object propertyValue, Object converted) {
        return isEqual(propertyValue, converted) || algorithm.test(propertyValue, converted);
    }

    public String toString() {
        if (string == null) {
            StringBuilder builder = new StringBuilder();

            builder.append('(');
            builder.append(attribute);
            builder.append("~=");
            builder.append(Substr.escape(value));
            builder.append(')');

            string = builder.toString();
        }
        return string;
    }
}
