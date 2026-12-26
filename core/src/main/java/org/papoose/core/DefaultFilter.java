// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Filter;
import org.osgi.framework.ServiceReference;
import org.papoose.core.filter.Expr;

import java.util.Collections;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.Map;
import java.util.TreeMap;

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
            caseInsensitive.map.put(key, value);
        }

        return expr.match(caseInsensitive);
    }

    /**
     * Matches a dictionary. The keys are not case sensitive. The filter ignores each key that is
     * not a {@link String}. A {@code null} dictionary matches as a dictionary with no entries.
     *
     * @param dictionary the dictionary to match, or {@code null}
     * @return {@code true} if the dictionary matches this filter
     */
    @Override
    @SuppressWarnings("rawtypes")
    public boolean match(Dictionary dictionary) {
        CaseInsensitiveDictionary caseInsensitive = new CaseInsensitiveDictionary();

        if (dictionary != null) {
            for (Enumeration enumeration = dictionary.keys(); enumeration.hasMoreElements(); ) {
                Object key = enumeration.nextElement();
                if (key instanceof String) {
                    caseInsensitive.map.put((String) key, dictionary.get(key));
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

    /** A read-only dictionary with keys that are not case sensitive. */
    private static final class CaseInsensitiveDictionary extends Dictionary<String, Object> {
        private final Map<String, Object> map = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

        @Override
        public int size() {
            return map.size();
        }

        @Override
        public boolean isEmpty() {
            return map.isEmpty();
        }

        @Override
        public Enumeration<String> keys() {
            return Collections.enumeration(map.keySet());
        }

        @Override
        public Enumeration<Object> elements() {
            return Collections.enumeration(map.values());
        }

        @Override
        public Object get(Object key) {
            return key instanceof String ? map.get(key) : null;
        }

        @Override
        public Object put(String key, Object value) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Object remove(Object key) {
            throw new UnsupportedOperationException();
        }
    }
}
