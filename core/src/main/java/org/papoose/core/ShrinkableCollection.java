// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.util.AbstractCollection;
import java.util.Collection;
import java.util.Iterator;

/**
 * A view of a collection that permits removal but not addition. A removal through the view changes
 * the backing collection.
 *
 * @param <E> the type of the elements
 */
class ShrinkableCollection<E> extends AbstractCollection<E> {
    private final Collection<E> collection;

    ShrinkableCollection(Collection<E> collection) {
        assert collection != null;

        this.collection = collection;
    }

    @Override
    public Iterator<E> iterator() {
        return collection.iterator();
    }

    @Override
    public int size() {
        return collection.size();
    }

    /**
     * Does not add the element.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public boolean add(E element) {
        throw new UnsupportedOperationException();
    }

    /**
     * Does not add the elements.
     *
     * @throws UnsupportedOperationException always, also for an empty argument
     */
    @Override
    public boolean addAll(Collection<? extends E> elements) {
        throw new UnsupportedOperationException();
    }
}
