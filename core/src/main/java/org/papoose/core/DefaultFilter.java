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

    @Override
    public boolean match(ServiceReference serviceReference) {
        return match(
                ((ServiceRegistrationImpl.ServiceReferenceImpl) serviceReference).getProperties());
    }

    @Override
    @SuppressWarnings("rawtypes")
    public boolean match(final Dictionary dictionary) {
        Dictionary<String, Object> caseInsensitive =
                new Dictionary<String, Object>() {
                    final Map<String, Object> map = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

                    {
                        for (Enumeration enumeration = dictionary.keys();
                                enumeration.hasMoreElements(); ) {
                            Object key = enumeration.nextElement();
                            map.put(key.toString(), dictionary.get(key));
                        }
                    }

                    public int size() {
                        return map.size();
                    }

                    public boolean isEmpty() {
                        return map.isEmpty();
                    }

                    public Enumeration<String> keys() {
                        return Collections.enumeration(map.keySet());
                    }

                    public Enumeration<Object> elements() {
                        return Collections.enumeration(map.values());
                    }

                    @SuppressWarnings({"SuspiciousMethodCalls"})
                    public Object get(Object key) {
                        return map.get(key);
                    }

                    public Object put(String key, Object value) {
                        throw new UnsupportedOperationException();
                    }

                    public Object remove(Object key) {
                        throw new UnsupportedOperationException();
                    }
                };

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
}
