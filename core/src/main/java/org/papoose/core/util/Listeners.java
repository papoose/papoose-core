// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * A set of listeners that receive events through a {@link Functor}.
 *
 * @param <L> the listener type
 * @param <E> the event type
 */
public class Listeners<L, E> {
    private final Set<L> listeners = new CopyOnWriteArraySet<>();
    private final Functor<L, E> functor;

    /**
     * Creates an empty set of listeners.
     *
     * @param functor the functor that sends each event to a listener
     */
    public Listeners(Functor<L, E> functor) {
        this.functor = functor;
    }

    /**
     * Adds a listener. If the set already contains the listener, this method does nothing.
     *
     * @param listener the listener to add
     */
    public void addListener(L listener) {
        if (listeners.contains(listener)) {
            return;
        }
        listeners.add(listener);
    }

    /**
     * Removes a listener.
     *
     * @param listener the listener to remove
     */
    public void removeListener(L listener) {
        listeners.remove(listener);
    }

    /** Removes all listeners. */
    public void clear() {
        listeners.clear();
    }

    /**
     * Sends the event to each listener through the functor.
     *
     * @param event the event to send
     */
    public void fireEvent(E event) {
        for (L listener : listeners) {
            functor.fire(listener, event);
        }
    }

    /**
     * Sends one event to one listener.
     *
     * @param <T> the listener type
     * @param <E> the event type
     */
    public interface Functor<T, E> {
        /**
         * Sends the event to the listener.
         *
         * @param listener the listener that receives the event
         * @param event the event to send
         */
        public void fire(T listener, E event);
    }
}
