// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

/**
 * A bundle activator whose {@code stop} method starts its bundle again. Each call of the {@code
 * stop} method adds one to the number in the property {@code fixture.stopped.<symbolic name>}. The
 * first call starts the bundle with its activation policy, stops the bundle, and then starts the
 * bundle without its activation policy.
 */
public class RestartingStopActivator implements BundleActivator {
    @Override
    public void start(BundleContext context) {}

    @Override
    public void stop(BundleContext context) throws Exception {
        Bundle bundle = context.getBundle();
        String stopped = RecordingActivator.STOPPED + bundle.getSymbolicName();
        int calls = Integer.getInteger(stopped, 0) + 1;

        System.setProperty(stopped, Integer.toString(calls));

        if (calls == 1) {
            bundle.start(Bundle.START_ACTIVATION_POLICY);
            bundle.stop();
            bundle.start();
        }
    }
}
