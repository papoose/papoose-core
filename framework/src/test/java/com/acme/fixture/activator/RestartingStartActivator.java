// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import com.acme.fixture.Marker;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;

/**
 * A bundle activator whose {@code start} method tries to start its bundle again. Each call of the
 * {@code start} method adds one to the number in the property {@code fixture.started.<symbolic
 * name>}. The first call loads {@link Marker} from the bundle. Then it tries to start the bundle
 * without its activation policy and with its activation policy. Each {@link BundleException} of
 * these starts adds one to the number in the property {@code fixture.rejected.<symbolic name>}.
 * Each call of the {@code stop} method adds one to the number in the property {@code
 * fixture.stopped.<symbolic name>}.
 */
public class RestartingStartActivator implements BundleActivator {
    /** The prefix of the property that counts the rejected starts. */
    public static final String REJECTED = "fixture.rejected.";

    @Override
    public void start(BundleContext context) throws Exception {
        Bundle bundle = context.getBundle();
        int calls = count(RecordingActivator.STARTED + bundle.getSymbolicName());

        if (calls == 1) {
            bundle.loadClass(Marker.class.getName());
            tryStart(bundle, 0);
            tryStart(bundle, Bundle.START_ACTIVATION_POLICY);
        }
    }

    @Override
    public void stop(BundleContext context) {
        Bundle bundle = context.getBundle();

        count(RecordingActivator.STOPPED + bundle.getSymbolicName());
    }

    private static void tryStart(Bundle bundle, int options) {
        try {
            bundle.start(options);
        } catch (BundleException expected) {
            count(REJECTED + bundle.getSymbolicName());
        }
    }

    private static int count(String property) {
        int calls = Integer.getInteger(property, 0) + 1;

        System.setProperty(property, Integer.toString(calls));

        return calls;
    }
}
