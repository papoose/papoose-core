// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

/** */
class Equal extends CompareExpr {
    private static final Object FALSE =
            new Object() {
                public boolean equals(Object obj) {
                    return false;
                }

                public int hashCode() {
                    return System.identityHashCode(this);
                }
            };

    private transient volatile String string;

    public Equal(String attribute, String value) {
        super(attribute, value);
    }

    protected boolean testPair(Object object, Object value) {
        return value.equals(object);
    }

    protected Object getFalseObject() {
        return FALSE;
    }

    public String toString() {
        if (string == null) {
            StringBuilder builder = new StringBuilder();

            builder.append('(');
            builder.append(attribute);
            builder.append('=');
            builder.append(value);
            builder.append(')');

            string = builder.toString();
        }
        return string;
    }
}
