// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.AllServiceListener;
import org.osgi.framework.Filter;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceListener;

/**
 * A service listener that holds a delegate service listener and a filter. This listener passes each
 * service event to the delegate. Two instances are equal when they hold the same delegate.
 */
public class ServiceListenerWithFilter implements AllServiceListener {
    private final ServiceListener delegate;
    private final Filter filter;

    ServiceListenerWithFilter(ServiceListener delegate) {
        this(delegate, DefaultFilter.TRUE);
    }

    ServiceListenerWithFilter(ServiceListener delegate, Filter filter) {
        assert delegate != null;
        assert filter != null;

        this.delegate = delegate;
        this.filter = filter;
    }

    /**
     * Returns the filter of this listener. The filter is {@code DefaultFilter.TRUE} when the
     * constructor receives no filter.
     *
     * @return the filter of this listener
     */
    public Filter getFilter() {
        return filter;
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
        return delegate.hashCode();
    }
}
