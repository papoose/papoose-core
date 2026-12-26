// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

/** */
class Greater extends CompareExpr {
    private transient volatile String string;

    Greater(String attribute, String value) {
        super(attribute, value);
    }

    @SuppressWarnings("unchecked")
    protected boolean testPair(Object propertyValue, Object converted) {
        if (propertyValue instanceof Comparable) {
            return ((Comparable<Object>) propertyValue).compareTo(converted) >= 0;
        }
        return propertyValue.equals(converted);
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
