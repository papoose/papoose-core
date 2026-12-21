// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;

/**
 * A bundle activator whose {@code start} method sets the system property {@code
 * fixture.system.state} to the state of the system bundle. If the framework property {@code
 * fixture.stop.system} is {@code true}, the {@code start} method then stops the system bundle.
 */
public class SystemStoppingActivator implements BundleActivator {
    /** The framework property that makes the {@code start} method stop the system bundle. */
    public static final String STOP = "fixture.stop.system";

    /** The system property that the {@code start} method sets. */
    public static final String STATE = "fixture.system.state";

    @Override
    public void start(BundleContext context) throws BundleException {
        Bundle systemBundle = context.getBundle(0);
        int state = systemBundle.getState();

        System.setProperty(STATE, Integer.toString(state));

        String stop = context.getProperty(STOP);
        if (Boolean.parseBoolean(stop)) {
            systemBundle.stop();
        }
    }

    @Override
    public void stop(BundleContext context) {}
}
