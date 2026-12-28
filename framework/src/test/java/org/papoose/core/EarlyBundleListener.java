// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.SynchronousBundleListener;

import java.util.function.Consumer;

/**
 * A boot level service that gives each bundle event to an action. The action gets an event before
 * the boot level services that start after this service.
 */
public class EarlyBundleListener implements SynchronousBundleListener {
    private static volatile Consumer<BundleEvent> action = event -> {};

    private BundleContext context;

    /**
     * Sets the action for all instances.
     *
     * @param action the action that gets each bundle event
     */
    public static void setAction(Consumer<BundleEvent> action) {
        EarlyBundleListener.action = action;
    }

    /**
     * Adds this listener to the system bundle.
     *
     * @param framework the framework of the service
     */
    public void start(Papoose framework) {
        context = framework.getSystemBundleContext();
        context.addBundleListener(this);
    }

    /** Removes this listener from the system bundle. */
    public void stop() {
        context.removeBundleListener(this);
    }

    @Override
    public void bundleChanged(BundleEvent event) {
        action.accept(event);
    }
}
