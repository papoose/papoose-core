// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

/**
 * A bundle activator whose {@code start} method always starts its bundle. Each call of the {@code
 * start} method adds one to the number in the property {@code fixture.started.<symbolic name>}.
 * Each call of the {@code stop} method adds one to the number in the property {@code
 * fixture.stopped.<symbolic name>}. The {@code start} method throws the exception of the nested
 * start.
 */
public class StartingStartActivator implements BundleActivator {
    @Override
    public void start(BundleContext context) throws Exception {
        Bundle bundle = context.getBundle();

        count(RecordingActivator.STARTED + bundle.getSymbolicName());
        bundle.start();
    }

    @Override
    public void stop(BundleContext context) {
        Bundle bundle = context.getBundle();

        count(RecordingActivator.STOPPED + bundle.getSymbolicName());
    }

    private static void count(String property) {
        int calls = Integer.getInteger(property, 0) + 1;

        System.setProperty(property, Integer.toString(calls));
    }
}
