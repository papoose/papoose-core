// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Filter;
import org.osgi.framework.ServiceReference;
import org.papoose.core.filter.Expr;

import java.util.Dictionary;
import java.util.Enumeration;

/** A filter that matches service properties and dictionaries against a filter expression. */
public class DefaultFilter implements Filter {
    /** A filter that matches every service reference and every dictionary. */
    public static final Filter TRUE =
            new Filter() {
                public boolean match(ServiceReference serviceReference) {
                    return true;
                }

                @SuppressWarnings("rawtypes")
                public boolean match(Dictionary dictionary) {
                    return true;
                }

                @SuppressWarnings("rawtypes")
                public boolean matchCase(Dictionary dictionary) {
                    return true;
                }
            };

    /** A filter that matches no service reference and no dictionary. */
    public static final Filter FALSE =
            new Filter() {
                public boolean match(ServiceReference serviceReference) {
                    return false;
                }

                @SuppressWarnings("rawtypes")
                public boolean match(Dictionary dictionary) {
                    return false;
                }

                @SuppressWarnings("rawtypes")
                public boolean matchCase(Dictionary dictionary) {
                    return false;
                }
            };

    private final Expr expr;

    /**
     * Creates a filter for the given filter expression.
     *
     * @param expr the filter expression, which must not be {@code null}
     */
    public DefaultFilter(Expr expr) {
        assert expr != null;

        this.expr = expr;
    }

    /**
     * Matches the properties of a service reference. The reference can be of any implementation.
     * The keys of the properties are not case sensitive.
     *
     * @param serviceReference the service reference to match
     * @return {@code true} if the properties of the service reference match this filter
     */
    @Override
    public boolean match(ServiceReference serviceReference) {
        CaseInsensitiveDictionary caseInsensitive = new CaseInsensitiveDictionary();

        for (String key : serviceReference.getPropertyKeys()) {
            Object value = serviceReference.getProperty(key);
            if (value != null) {
                caseInsensitive.put(key, value);
            }
        }

        return expr.match(caseInsensitive);
    }

    /**
     * Matches a dictionary. The keys are not case sensitive. The filter ignores each key that is
     * not a {@link String}. A {@code null} dictionary matches as a dictionary with no entries.
     *
     * @param dictionary the dictionary to match, or {@code null}
     * @return {@code true} if the dictionary matches this filter
     * @throws IllegalArgumentException if the dictionary has two keys that differ only in case
     */
    @Override
    @SuppressWarnings("rawtypes")
    public boolean match(Dictionary dictionary) {
        CaseInsensitiveDictionary caseInsensitive = new CaseInsensitiveDictionary();

        if (dictionary != null) {
            for (Enumeration enumeration = dictionary.keys(); enumeration.hasMoreElements(); ) {
                Object key = enumeration.nextElement();
                if (key instanceof String) {
                    Object value = dictionary.get(key);
                    if (value != null) {
                        Object previous = caseInsensitive.put((String) key, value);
                        if (previous != null) {
                            throw new IllegalArgumentException(
                                    "The dictionary has case variants of the key: " + key);
                        }
                    }
                }
            }
        }

        return expr.match(caseInsensitive);
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public boolean matchCase(Dictionary dictionary) {
        return expr.match(dictionary);
    }

    @Override
    public String toString() {
        return expr.toString();
    }

    /**
     * Returns whether an object is a filter with the same filter string as this filter.
     *
     * @param obj the object to compare with this filter
     * @return {@code true} if {@code obj} is a {@link Filter} and its {@code toString} result is
     *     equal to the {@code toString} result of this filter
     */
    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Filter)) {
            return false;
        }

        String other = obj.toString();

        return toString().equals(other);
    }

    /**
     * Returns the hash code of the filter string.
     *
     * @return the hash code of the {@code toString} result of this filter
     */
    @Override
    public int hashCode() {
        return toString().hashCode();
    }
}
