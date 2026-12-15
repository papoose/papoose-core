// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.papoose.core.mock.MockBundleStore;
import org.papoose.core.mock.MockStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/** Tests the release of factory services by {@link ServiceRegistry} when the factory throws. */
public class ServiceRegistryUnregisterTest {
    private static final String RUNNABLE = Runnable.class.getName();

    private Papoose papoose;
    private BundleContext context;

    @Before
    public void setUp() throws Exception {
        papoose =
                new Papoose(new MockStore(), new ScheduledThreadPoolExecutor(1), new Properties());
        papoose.start();

        context = papoose.getSystemBundleContext();
    }

    @After
    public void tearDown() throws Exception {
        papoose.stop();
        papoose.waitForStop(0);
    }

    @Test
    public void unregisterReleasesEachUsingBundleWhenTheFactoryThrows() throws Exception {
        ThrowingFactory factory = new ThrowingFactory(new RuntimeException());
        ServiceRegistration registration = context.registerService(RUNNABLE, factory, null);
        ServiceReference reference = registration.getReference();
        BundleController second =
                new BundleController(papoose, new MockBundleStore(1, "mock:location"));
        context.getService(reference);
        papoose.getServiceRegistry().getService(second, reference);

        registration.unregister();

        Assert.assertEquals(2, factory.bundles.size());
        Assert.assertTrue(factory.bundles.contains(second));
        Bundle systemBundle = context.getBundle();
        Assert.assertTrue(factory.bundles.contains(systemBundle));
        Assert.assertNull(reference.getUsingBundles());
        Assert.assertNull(context.getService(reference));
    }

    @Test
    public void ungetServiceCallsTheFactoryOnceWhenTheFactoryThrows() throws Exception {
        ThrowingFactory factory = new ThrowingFactory(new RuntimeException());
        ServiceRegistration registration = context.registerService(RUNNABLE, factory, null);
        ServiceReference reference = registration.getReference();
        Object service = context.getService(reference);

        context.ungetService(reference);

        Assert.assertEquals(1, factory.bundles.size());
        Bundle systemBundle = context.getBundle();
        Assert.assertSame(systemBundle, factory.bundles.get(0));
        Assert.assertSame(registration, factory.registrations.get(0));
        Assert.assertSame(service, factory.services.get(0));

        registration.unregister();

        Assert.assertEquals(1, factory.bundles.size());
        Assert.assertNull(context.getServiceReferences(RUNNABLE, null));
    }

    @Test
    public void ungetServiceReturnsTrueWhenTheFactoryThrows() throws Exception {
        ThrowingFactory factory = new ThrowingFactory(new RuntimeException());
        ServiceRegistration registration = context.registerService(RUNNABLE, factory, null);
        ServiceReference reference = registration.getReference();
        context.getService(reference);

        Assert.assertTrue(context.ungetService(reference));
        Assert.assertNull(reference.getUsingBundles());
        Assert.assertFalse(context.ungetService(reference));

        registration.unregister();
    }

    /** Records each {@code ungetService} call, then throws the given exception. */
    private static class ThrowingFactory implements ServiceFactory {
        private final RuntimeException exception;
        private final List<Bundle> bundles = new ArrayList<>();
        private final List<ServiceRegistration> registrations = new ArrayList<>();
        private final List<Object> services = new ArrayList<>();

        ThrowingFactory(RuntimeException exception) {
            this.exception = exception;
        }

        @Override
        public Object getService(Bundle bundle, ServiceRegistration registration) {
            return (Runnable) () -> {};
        }

        @Override
        public synchronized void ungetService(
                Bundle bundle, ServiceRegistration registration, Object service) {
            bundles.add(bundle);
            registrations.add(registration);
            services.add(service);
            throw exception;
        }
    }
}
