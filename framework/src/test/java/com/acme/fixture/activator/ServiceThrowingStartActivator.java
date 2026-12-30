// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.FrameworkListener;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.SynchronousBundleListener;

import java.util.concurrent.Callable;

/**
 * A bundle activator whose {@code start} method throws an exception after it uses the framework.
 * The method gets the {@link Runnable} service, and it registers two {@link Callable} services. It
 * adds a service listener, a synchronous bundle listener and a framework listener. Each listener
 * runs the {@link Runnable} service at each event.
 *
 * <p>The activator is the service factory of the {@link Callable} services. Its {@code
 * ungetService} method throws an {@link InternalError}.
 */
public class ServiceThrowingStartActivator implements BundleActivator, ServiceFactory {
    @Override
    public void start(BundleContext context) throws Exception {
        ServiceReference reference = context.getServiceReference(Runnable.class.getName());
        Runnable runnable = (Runnable) context.getService(reference);
        ServiceListener serviceListener = event -> runnable.run();
        SynchronousBundleListener bundleListener = event -> runnable.run();
        FrameworkListener frameworkListener = event -> runnable.run();

        context.registerService(Callable.class.getName(), this, null);
        context.registerService(Callable.class.getName(), this, null);
        context.addServiceListener(serviceListener);
        context.addBundleListener(bundleListener);
        context.addFrameworkListener(frameworkListener);

        throw new Exception("The start method of the activator fails");
    }

    @Override
    public void stop(BundleContext context) {}

    @Override
    public Object getService(Bundle bundle, ServiceRegistration registration) {
        return (Callable<String>) () -> "service";
    }

    @Override
    public void ungetService(Bundle bundle, ServiceRegistration registration, Object service) {
        throw new InternalError("The service factory fails");
    }
}
