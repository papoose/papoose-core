// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;

/**
 * A bundle activator that gets the {@link Runnable} service in its {@code start} method. Its {@code
 * stop} method does not unget the service.
 */
public class ServiceUsingActivator implements BundleActivator {
    @Override
    public void start(BundleContext context) {
        ServiceReference reference = context.getServiceReference(Runnable.class.getName());
        context.getService(reference);
    }

    @Override
    public void stop(BundleContext context) {}
}
