// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.FrameworkListener;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.papoose.core.mock.MockBundleStore;
import org.papoose.core.mock.MockStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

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

    @Test
    public void ungetServiceFiresAnErrorEventWhenTheFactoryThrows() throws Exception {
        RuntimeException exception = new RuntimeException();
        ThrowingFactory factory = new ThrowingFactory(exception);
        ServiceRegistration registration = context.registerService(RUNNABLE, factory, null);
        ServiceReference reference = registration.getReference();
        context.getService(reference);
        BlockingQueue<FrameworkEvent> events = new LinkedBlockingQueue<>();
        FrameworkListener listener = events::add;
        context.addFrameworkListener(listener);

        Assert.assertTrue(context.ungetService(reference));

        Assert.assertNull(reference.getUsingBundles());
        List<FrameworkEvent> errors = drainErrorEvents(events);
        Assert.assertEquals(1, errors.size());
        Assert.assertSame(context.getBundle(), errors.get(0).getBundle());
        Assert.assertSame(exception, errors.get(0).getThrowable());

        context.removeFrameworkListener(listener);
        registration.unregister();
    }

    @Test
    public void unregisterFiresAnErrorEventWhenTheFactoryThrows() throws Exception {
        RuntimeException exception = new RuntimeException();
        ThrowingFactory factory = new ThrowingFactory(exception);
        ServiceRegistration registration = context.registerService(RUNNABLE, factory, null);
        ServiceReference reference = registration.getReference();
        context.getService(reference);
        BlockingQueue<FrameworkEvent> events = new LinkedBlockingQueue<>();
        FrameworkListener listener = events::add;
        context.addFrameworkListener(listener);

        registration.unregister();

        Assert.assertEquals(1, factory.bundles.size());
        Assert.assertNull(context.getServiceReferences(RUNNABLE, null));
        List<FrameworkEvent> errors = drainErrorEvents(events);
        Assert.assertEquals(1, errors.size());
        Assert.assertSame(context.getBundle(), errors.get(0).getBundle());
        Assert.assertSame(exception, errors.get(0).getThrowable());

        context.removeFrameworkListener(listener);
    }

    @Test
    public void ungetServiceCompletesWhenTheErrorEventCannotBeFired() throws Exception {
        ThreadPoolExecutor executor =
                new ThreadPoolExecutor(1, 1, 60, TimeUnit.SECONDS, new LinkedBlockingQueue<>());
        Papoose other = new Papoose(new MockStore(), executor, new Properties());
        other.start();
        BundleContext otherContext = other.getSystemBundleContext();
        ThrowingFactory factory = new ThrowingFactory(new RuntimeException());
        ServiceRegistration registration = otherContext.registerService(RUNNABLE, factory, null);
        ServiceReference reference = registration.getReference();
        otherContext.getService(reference);
        otherContext.addFrameworkListener(event -> {});
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);

        Assert.assertTrue(otherContext.ungetService(reference));

        Assert.assertEquals(1, factory.bundles.size());
        Assert.assertNull(reference.getUsingBundles());
    }

    /**
     * Fires a marker event, then returns the {@code ERROR} events that the listener got before the
     * marker. The serial executor of a bundle delivers its events in order.
     */
    private List<FrameworkEvent> drainErrorEvents(BlockingQueue<FrameworkEvent> events)
            throws InterruptedException {
        FrameworkEvent marker = new FrameworkEvent(FrameworkEvent.INFO, context.getBundle(), null);
        papoose.getBundleManager().fireFrameworkEvent(marker);

        List<FrameworkEvent> errors = new ArrayList<>();
        FrameworkEvent event;
        while ((event = events.poll(10, TimeUnit.SECONDS)) != marker) {
            Assert.assertNotNull("The marker event did not arrive", event);
            if (event.getType() == FrameworkEvent.ERROR) {
                errors.add(event);
            }
        }
        return errors;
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
