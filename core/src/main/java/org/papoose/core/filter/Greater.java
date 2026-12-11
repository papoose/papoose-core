// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

/** */
class Greater extends CompareExpr {
    private transient volatile String string;

    public Greater(String attribute, String value) {
        super(attribute, value);
    }

    protected boolean testPair(Object value, Object object) {
        return ((Comparable<Object>) value).compareTo(object) <= 0;
    }

    protected Object getFalseObject() {
        return FALSE;
    }

    private static final Object FALSE =
            new Comparable<Object>() {
                public int compareTo(Object o) {
                    return 1;
                }

                public boolean equals(Object obj) {
                    return false;
                }

                public int hashCode() {
                    return System.identityHashCode(this);
                }
            };

    public String toString() {
        if (string == null) {
            StringBuilder builder = new StringBuilder();

            builder.append('(');
            builder.append(attribute);
            builder.append(">=");
            builder.append(value);
            builder.append(')');

            string = builder.toString();
        }
        return string;
    }
}
