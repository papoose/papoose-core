// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;

/**
 * A bundle activator whose {@code start} method runs the {@link Runnable} service, if the service
 * is registered. The activator counts its {@code start} calls in the property {@code
 * fixture.started.<symbolic name>}. It counts its {@code stop} calls in the property {@code
 * fixture.stopped.<symbolic name>}.
 */
public class RunnableStartActivator implements BundleActivator {
    private String symbolicName;

    @Override
    public void start(BundleContext context) {
        symbolicName = context.getBundle().getSymbolicName();
        count(RecordingActivator.STARTED + symbolicName);

        ServiceReference reference = context.getServiceReference(Runnable.class.getName());
        if (reference != null) {
            Runnable runnable = (Runnable) context.getService(reference);

            runnable.run();
        }
    }

    @Override
    public void stop(BundleContext context) {
        count(RecordingActivator.STOPPED + symbolicName);
    }

    private static void count(String property) {
        int calls = Integer.getInteger(property, 0) + 1;

        System.setProperty(property, Integer.toString(calls));
    }
}
