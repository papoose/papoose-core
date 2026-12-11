// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import java.util.Dictionary;

/** */
class Or implements Expr {
    private final Expr[] expressions;
    private transient volatile String string;

    public Or(Expr[] expressions) {
        assert expressions != null;
        assert expressions.length != 0;

        this.expressions = expressions;
    }

    public boolean match(Dictionary<String, Object> dictionary) {
        for (Expr expr : expressions) {
            if (expr.match(dictionary)) {
                return true;
            }
        }
        return false;
    }

    public String toString() {
        if (string == null) {
            StringBuilder builder = new StringBuilder();

            builder.append("(|");

            for (Expr expr : expressions) {
                builder.append(expr.toString());
            }

            builder.append(')');

            string = builder.toString();
        }
        return string;
    }
}
