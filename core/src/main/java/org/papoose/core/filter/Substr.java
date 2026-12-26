// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import org.papoose.core.util.Util;

import java.util.Collection;
import java.util.Dictionary;

/** */
class Substr implements Expr {
    private final String attribute;
    private final String[] values;
    private transient volatile String string;

    Substr(String attribute, String[] values) {
        assert attribute != null;
        assert values != null;
        assert values.length >= 2;

        this.attribute = attribute;
        this.values = values;
    }

    public boolean match(Dictionary<String, Object> dictionary) {
        Object test = dictionary.get(attribute);
        if (test instanceof String) {
            return match((String) test);
        } else if (test instanceof String[]) {
            for (String element : (String[]) test) {
                if (element != null && match(element)) {
                    return true;
                }
            }
            return false;
        } else if (test instanceof Collection) {
            for (Object element : (Collection<?>) test) {
                if (element instanceof String && match((String) element)) {
                    return true;
                }
            }
            return false;
        } else {
            return false;
        }
    }

    protected boolean match(String test) {
        return Util.match(values, test);
    }

    public String toString() {
        if (string == null) {
            StringBuilder builder = new StringBuilder();

            builder.append('(');
            builder.append(attribute);
            builder.append('=');
            if (values[0].length() != 0) {
                builder.append(escape(values[0]));
            }
            builder.append('*');
            for (int i = 1; i < values.length - 1; i++) {
                builder.append(escape(values[i]));
                builder.append('*');
            }
            if (values[values.length - 1].length() != 0) {
                builder.append(escape(values[values.length - 1]));
            }
            builder.append(')');

            string = builder.toString();
        }
        return string;
    }

    /**
     * Adds a backslash before each backslash, '(', ')' and '*' in a filter value.
     *
     * @param string the value
     * @return the value as it appears in a filter string
     */
    static StringBuilder escape(String string) {
        StringBuilder builder = new StringBuilder();

        for (int i = 0; i < string.length(); i++) {
            char c = string.charAt(i);
            switch (c) {
                case '\\':
                    {
                        builder.append("\\\\");
                        break;
                    }
                case '(':
                    {
                        builder.append("\\(");
                        break;
                    }
                case '*':
                    {
                        builder.append("\\*");
                        break;
                    }
                case ')':
                    {
                        builder.append("\\)");
                        break;
                    }
                default:
                    builder.append(c);
            }
        }

        return builder;
    }
}
