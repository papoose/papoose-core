// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

/**
 * A bundle activator whose {@code start} method throws an exception. The {@code stop} method sets
 * the property {@code fixture.stopped.<symbolic name>} to {@code true}.
 */
public class ThrowingStartActivator implements BundleActivator {
    @Override
    public void start(BundleContext context) throws Exception {
        throw new Exception("The start method of the activator fails");
    }

    @Override
    public void stop(BundleContext context) {
        String symbolicName = context.getBundle().getSymbolicName();

        System.setProperty(RecordingActivator.STOPPED + symbolicName, "true");
    }
}
