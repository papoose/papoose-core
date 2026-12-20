// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.SynchronousBundleListener;

import java.util.ArrayList;
import java.util.List;

/**
 * Records the lifecycle events of one bundle with a synchronous bundle listener. The recorder
 * records the event types {@code LAZY_ACTIVATION}, {@code STARTING}, {@code STARTED}, {@code
 * STOPPING}, {@code STOPPED} and {@code UPDATED}. A synchronous listener gets each event before the
 * framework call that fires it returns.
 */
final class BundleEvents implements SynchronousBundleListener {
    private static final int TYPES =
            BundleEvent.LAZY_ACTIVATION
                    | BundleEvent.STARTING
                    | BundleEvent.STARTED
                    | BundleEvent.STOPPING
                    | BundleEvent.STOPPED
                    | BundleEvent.UPDATED;

    private final Bundle bundle;
    private final List<String> events = new ArrayList<>();

    private BundleEvents(Bundle bundle) {
        this.bundle = bundle;
    }

    /**
     * Adds a recorder for a bundle as a bundle listener of a bundle context.
     *
     * @param context the bundle context that gets the listener
     * @param bundle the bundle whose events the recorder records
     * @return the recorder
     */
    static BundleEvents record(BundleContext context, Bundle bundle) {
        BundleEvents recorder = new BundleEvents(bundle);
        context.addBundleListener(recorder);

        return recorder;
    }

    @Override
    public void bundleChanged(BundleEvent event) {
        if (event.getBundle() != bundle || (event.getType() & TYPES) == 0) {
            return;
        }

        synchronized (events) {
            events.add(name(event.getType()));
        }
    }

    /**
     * Returns the names of the recorded event types in the order of the events.
     *
     * @return a copy of the recorded names
     */
    List<String> get() {
        synchronized (events) {
            return new ArrayList<>(events);
        }
    }

    /** Removes the recorded events. */
    void clear() {
        synchronized (events) {
            events.clear();
        }
    }

    private static String name(int type) {
        switch (type) {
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
            default:
                return "UPDATED";
        }
    }
}
