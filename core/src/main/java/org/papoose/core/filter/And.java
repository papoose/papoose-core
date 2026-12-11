// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import java.util.Dictionary;

/** */
class And implements Expr {
    private final Expr[] expressions;
    private transient volatile String string;

    public And(Expr[] expressions) {
        assert expressions != null;
        assert expressions.length != 0;

        this.expressions = expressions;
    }

    public boolean match(Dictionary<String, Object> dictionary) {
        for (Expr expr : expressions) {
            if (!expr.match(dictionary)) {
                return false;
            }
        }
        return true;
    }

    public String toString() {
        if (string == null) {
            StringBuilder builder = new StringBuilder();

            builder.append("(&");

            for (Expr expr : expressions) {
                builder.append(expr.toString());
            }

            builder.append(')');

            string = builder.toString();
        }
        return string;
    }
}
