// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.util.Collections;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * A dictionary with keys that are not case sensitive. {@link String#CASE_INSENSITIVE_ORDER}
 * compares the keys. The dictionary keeps the case of the key that adds an entry. A later {@code
 * put} with a case variant of that key replaces only the value. Entries cannot be removed. This
 * class is not thread-safe.
 */
final class CaseInsensitiveDictionary extends Dictionary<String, Object> {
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
        return map.get(key);
    }

    @Override
    public Object put(String key, Object value) {
        Objects.requireNonNull(value, "value");

        return map.put(key, value);
    }

    @Override
    public Object remove(Object key) {
        throw new UnsupportedOperationException();
    }
}
