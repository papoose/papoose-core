// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;

/** A bundle activator whose {@code stop} method runs the {@link Runnable} service. */
public class RunnableStopActivator implements BundleActivator {
    @Override
    public void start(BundleContext context) {}

    @Override
    public void stop(BundleContext context) {
        ServiceReference reference = context.getServiceReference(Runnable.class.getName());
        Runnable runnable = (Runnable) context.getService(reference);

        runnable.run();
    }
}
