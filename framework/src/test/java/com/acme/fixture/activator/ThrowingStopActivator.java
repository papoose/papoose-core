// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

/**
 * A bundle activator whose {@code stop} method throws an exception. Before the {@code stop} method
 * throws, it adds one to the number in the property {@code fixture.stopped.<symbolic name>}.
 */
public class ThrowingStopActivator implements BundleActivator {
    @Override
    public void start(BundleContext context) {}

    @Override
    public void stop(BundleContext context) throws Exception {
        String symbolicName = context.getBundle().getSymbolicName();
        String stopped = RecordingActivator.STOPPED + symbolicName;
        int calls = Integer.getInteger(stopped, 0) + 1;

        System.setProperty(stopped, Integer.toString(calls));

        throw new Exception("The stop method of the activator fails");
    }
}
