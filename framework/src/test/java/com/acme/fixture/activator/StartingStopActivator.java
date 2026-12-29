// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

/**
 * A bundle activator whose {@code stop} method always starts its bundle. Each call of the {@code
 * start} method adds one to the number in the property {@code fixture.started.<symbolic name>}.
 * Each call of the {@code stop} method adds one to the number in the property {@code
 * fixture.stopped.<symbolic name>}. The {@code stop} method throws the exception of the start.
 */
public class StartingStopActivator implements BundleActivator {
    @Override
    public void start(BundleContext context) {
        Bundle bundle = context.getBundle();

        count(RecordingActivator.STARTED + bundle.getSymbolicName());
    }

    @Override
    public void stop(BundleContext context) throws Exception {
        Bundle bundle = context.getBundle();

        count(RecordingActivator.STOPPED + bundle.getSymbolicName());
        bundle.start();
    }

    private static void count(String property) {
        int calls = Integer.getInteger(property, 0) + 1;

        System.setProperty(property, Integer.toString(calls));
    }
}
