// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

/**
 * A bundle activator that records its calls in system properties. The {@code start} method sets the
 * property {@code fixture.started.<symbolic name>} to {@code true}. The {@code stop} method sets
 * the property {@code fixture.stopped.<symbolic name>} to the state of the system bundle.
 */
public class RecordingActivator implements BundleActivator {
    /** The prefix of the property that the {@code start} method sets. */
    public static final String STARTED = "fixture.started.";

    /** The prefix of the property that the {@code stop} method sets. */
    public static final String STOPPED = "fixture.stopped.";

    @Override
    public void start(BundleContext context) {
        String symbolicName = context.getBundle().getSymbolicName();

        System.setProperty(STARTED + symbolicName, "true");
    }

    @Override
    public void stop(BundleContext context) {
        String symbolicName = context.getBundle().getSymbolicName();
        Bundle systemBundle = context.getBundle(0);
        int state = systemBundle.getState();

        System.setProperty(STOPPED + symbolicName, Integer.toString(state));
    }
}
