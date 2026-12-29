// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

/**
 * A bundle activator whose {@code stop} method updates its bundle. The first call of the {@code
 * stop} method sets the property {@code fixture.stopped.<symbolic name>} to {@code true}. Then it
 * updates the bundle from its update location, starts the bundle, and throws an exception. A call
 * does nothing if the property has a value.
 */
public class UpdatingStopActivator implements BundleActivator {
    @Override
    public void start(BundleContext context) {}

    @Override
    public void stop(BundleContext context) throws Exception {
        Bundle bundle = context.getBundle();
        String stopped = RecordingActivator.STOPPED + bundle.getSymbolicName();

        if (System.getProperty(stopped) != null) {
            return;
        }

        System.setProperty(stopped, "true");
        bundle.update();
        bundle.start();

        throw new Exception("The stop method of the activator fails");
    }
}
