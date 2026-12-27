// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.SynchronousBundleListener;

import java.util.ArrayList;
import java.util.List;

/**
 * Records all bundle events of all bundles with a synchronous bundle listener. Each record is the
 * name of the event type, a space and the symbolic name of the bundle, for example {@code "RESOLVED
 * h"}.
 */
final class BundleEventLog implements SynchronousBundleListener {
    private final List<String> events = new ArrayList<>();

    private BundleEventLog() {}

    /**
     * Adds a new log as a bundle listener of a bundle context.
     *
     * @param context the bundle context that gets the listener
     * @return the log
     */
    static BundleEventLog record(BundleContext context) {
        BundleEventLog log = new BundleEventLog();
        context.addBundleListener(log);

        return log;
    }

    @Override
    public void bundleChanged(BundleEvent event) {
        String record = name(event.getType()) + " " + event.getBundle().getSymbolicName();

        synchronized (events) {
            events.add(record);
        }
    }

    /**
     * Returns the records in the order of the events.
     *
     * @return a copy of the records
     */
    List<String> get() {
        synchronized (events) {
            return new ArrayList<>(events);
        }
    }

    /** Removes the records. */
    void clear() {
        synchronized (events) {
            events.clear();
        }
    }

    private static String name(int type) {
        switch (type) {
            case BundleEvent.INSTALLED:
                return "INSTALLED";
            case BundleEvent.RESOLVED:
                return "RESOLVED";
            case BundleEvent.LAZY_ACTIVATION:
                return "LAZY_ACTIVATION";
            case BundleEvent.STARTING:
                return "STARTING";
            case BundleEvent.STARTED:
                return "STARTED";
            case BundleEvent.STOPPING:
                return "STOPPING";
            case BundleEvent.STOPPED:
                return "STOPPED";
            case BundleEvent.UPDATED:
                return "UPDATED";
            case BundleEvent.UNRESOLVED:
                return "UNRESOLVED";
            case BundleEvent.UNINSTALLED:
                return "UNINSTALLED";
            default:
                return "UNKNOWN";
        }
    }
}
