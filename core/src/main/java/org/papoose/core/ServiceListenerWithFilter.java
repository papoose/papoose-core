// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.AllServiceListener;
import org.osgi.framework.Filter;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceListener;

/**
 * A service listener that holds a delegate service listener, a filter and the registration of the
 * delegate. This listener passes each service event to the delegate. Two instances are equal when
 * they hold the same delegate.
 */
public class ServiceListenerWithFilter implements AllServiceListener {
    private final ServiceListener delegate;
    private final Filter filter;
    private final ServiceListenerInfo info;
    private volatile ServiceListenerWithFilter replacement;

    ServiceListenerWithFilter(ServiceListener delegate, Filter filter, ServiceListenerInfo info) {
        assert delegate != null;
        assert filter != null;
        assert info != null;

        this.delegate = delegate;
        this.filter = filter;
        this.info = info;
    }

    /**
     * Returns the filter of this listener. The filter is {@code DefaultFilter.TRUE} when the
     * listener was added with no filter.
     *
     * @return the filter of this listener
     */
    public Filter getFilter() {
        return filter;
    }

    /**
     * Returns the registration of the delegate.
     *
     * @return the registration that the listener hooks get for this listener
     */
    ServiceListenerInfo getInfo() {
        return info;
    }

    /**
     * Returns whether this listener holds a delegate.
     *
     * @param listener the delegate to look for
     * @return {@code true} if {@code listener} is the delegate of this listener
     */
    boolean wraps(ServiceListener listener) {
        return delegate == listener;
    }

    /**
     * Sets the registration that replaces this registration when the bundle adds the delegate
     * again. The caller must set it before it marks this registration removed.
     *
     * @param replacement the new registration, or {@code null} if the delegate is not added again
     */
    void setReplacement(ServiceListenerWithFilter replacement) {
        this.replacement = replacement;
    }

    /**
     * Returns the current registration of the delegate. A delegate that the bundle adds again
     * during an event delivery has a new registration with a new filter.
     *
     * @return this listener if it is not removed, the newest registration that replaced it, or
     *     {@code null} if the delegate is removed
     */
    ServiceListenerWithFilter current() {
        ServiceListenerWithFilter current = this;
        while (current != null && current.info.isRemoved()) {
            current = current.replacement;
        }

        return current;
    }

    @Override
    public void serviceChanged(ServiceEvent event) {
        delegate.serviceChanged(event);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        ServiceListenerWithFilter that = (ServiceListenerWithFilter) o;

        return delegate == that.delegate;
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(delegate);
    }
}
