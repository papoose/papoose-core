// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;


/**
 * @version $Rev$ $Date$
 */
public class Listeners<L, E>
{
    private final Set<L> listeners = new CopyOnWriteArraySet<L>();
    private final Functor<L, E> functor;

    public Listeners(Functor<L, E> functor)
    {
        this.functor = functor;
    }

    public void addListener(L listener)
    {
        if (listeners.contains(listener)) return;
        listeners.add(listener);
    }

    public void removeListener(L listener)
    {
        listeners.remove(listener);
    }

    public void clear()
    {
        listeners.clear();
    }

    public void fireEvent(E event)
    {
        for (L listener : listeners) functor.fire(listener, event);
    }

    public interface Functor<T, E>
    {
        public void fire(T listener, E event);
    }
}
