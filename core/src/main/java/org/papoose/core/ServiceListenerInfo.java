// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.BundleContext;
import org.osgi.framework.hooks.service.ListenerHook;

/**
 * The registration of one service listener. One object is for one life cycle of a listener, from
 * the add to the remove. The listener hooks get the same object in {@code added} and in {@code
 * removed}. The {@code equals} and {@code hashCode} methods use the identity of the object.
 */
final class ServiceListenerInfo implements ListenerHook.ListenerInfo {
    private final BundleContext bundleContext;
    private final String filter;
    private volatile boolean removed;

    /**
     * Creates the registration of a service listener.
     *
     * @param bundleContext the bundle context that added the listener
     * @param filter the filter string of the add, or {@code null} for no filter
     */
    ServiceListenerInfo(BundleContext bundleContext, String filter) {
        assert bundleContext != null;

        this.bundleContext = bundleContext;
        this.filter = filter;
    }

    /**
     * Returns the bundle context that added the listener.
     *
     * @return the same object that the constructor got
     */
    @Override
    public BundleContext getBundleContext() {
        return bundleContext;
    }

    @Override
    public String getFilter() {
        return filter;
    }

    @Override
    public boolean isRemoved() {
        return removed;
    }

    /**
     * Marks the listener as removed. After this call, {@link #isRemoved()} returns {@code true}.
     */
    void markRemoved() {
        removed = true;
    }
}
