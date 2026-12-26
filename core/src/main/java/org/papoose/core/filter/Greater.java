// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

/** */
class Greater extends CompareExpr {
    private transient volatile String string;

    Greater(String attribute, String value) {
        super(attribute, value);
    }

    protected boolean testPair(Object propertyValue, Object converted) {
        return compare(propertyValue, converted, result -> result >= 0);
    }

    public String toString() {
        if (string == null) {
            StringBuilder builder = new StringBuilder();

            builder.append('(');
            builder.append(attribute);
            builder.append(">=");
            builder.append(Substr.escape(value));
            builder.append(')');

            string = builder.toString();
        }
        return string;
    }
}
