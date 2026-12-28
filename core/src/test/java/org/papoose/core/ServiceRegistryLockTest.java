// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.papoose.core.mock.MockBundleStore;
import org.papoose.core.mock.MockStore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Tests that {@link ServiceRegistry} calls the code of bundles without the registry lock. */
public class ServiceRegistryLockTest {
    private static final String RUNNABLE = Runnable.class.getName();

    private final ExecutorService otherThread = Executors.newSingleThreadExecutor();

    private Papoose papoose;
    private BundleContext context;
    private ServiceRegistry registry;
    private BundleController bundle;

    @Before
    public void setUp() throws Exception {
        papoose =
                new Papoose(new MockStore(), new ScheduledThreadPoolExecutor(1), new Properties());
        papoose.start();

        context = papoose.getSystemBundleContext();
        registry = papoose.getServiceRegistry();
        bundle = new BundleController(papoose, new MockBundleStore(1, "mock:location"));
        bundle.setCurrentGeneration(new BundleGeneration(bundle, null));
    }

    @After
    public void tearDown() throws Exception {
        otherThread.shutdownNow();
        papoose.stop();
        papoose.waitForStop(0);
    }

    @Test
    public void otherThreadCanFindServicesWhileBundleServicesAreUnregistered() {
        register(new Factory());
        List<Boolean> found = new ArrayList<>();
        onUnregistering(() -> found.add(otherThreadCanFindServices()));

        registry.unregister(bundle);

        Assert.assertEquals(1, found.size());
        Assert.assertTrue(found.get(0));
    }

    @Test
    public void listenerCanUnregisterOtherServiceOfTheBundle() {
        List<ServiceRegistration> registrations = new ArrayList<>();
        registrations.add(register(new Factory()));
        registrations.add(register(new Factory()));
        List<ServiceReference> unregistered = new ArrayList<>();
        ServiceListener listener =
                event -> {
                    if (event.getType() != ServiceEvent.UNREGISTERING) {
                        return;
                    }

                    unregistered.add(event.getServiceReference());
                    if (unregistered.size() == 1) {
                        for (ServiceRegistration registration : registrations) {
                            if (!registration.getReference().equals(unregistered.get(0))) {
                                registration.unregister();
                            }
                        }
                    }
                };
        context.addServiceListener(listener);

        registry.unregister(bundle);

        context.removeServiceListener(listener);
        Assert.assertEquals(2, unregistered.size());
        Assert.assertNull(registry.getRegisteredServices(bundle));
    }

    @Test
    public void otherThreadCanFindServicesWhileUngetServiceCallsTheFactory() {
        Factory factory = new Factory();
        ServiceReference reference = registerInSystemBundle(factory);
        registry.getService(bundle, reference);
        List<Boolean> found = new ArrayList<>();
        factory.onUnget = () -> found.add(otherThreadCanFindServices());

        Assert.assertTrue(registry.ungetService(bundle, reference));

        Assert.assertEquals(1, found.size());
        Assert.assertTrue(found.get(0));
        Assert.assertNull(registry.getServicesInUse(bundle));
    }

    @Test
    public void otherThreadCanFindServicesWhileServicesOfAUserAreReleased() {
        Factory factory = new Factory();
        ServiceReference reference = registerInSystemBundle(factory);
        registry.getService(bundle, reference);
        List<Boolean> found = new ArrayList<>();
        factory.onUnget = () -> found.add(otherThreadCanFindServices());

        registry.ungetService(bundle);

        Assert.assertEquals(1, found.size());
        Assert.assertTrue(found.get(0));
        Assert.assertNull(registry.getServicesInUse(bundle));
    }

    @Test
    public void getServiceDuringUngetServiceOfTheFactoryKeepsTheNewService() {
        Factory factory = new Factory();
        ServiceReference reference = registerInSystemBundle(factory);
        Object first = registry.getService(bundle, reference);
        List<Object> services = new ArrayList<>();
        factory.onUnget = () -> services.add(registry.getService(bundle, reference));

        Assert.assertTrue(registry.ungetService(bundle, reference));

        Assert.assertEquals(1, services.size());
        Assert.assertNotNull(services.get(0));
        Assert.assertNotSame(first, services.get(0));
        Assert.assertEquals(1, registry.getServicesInUse(bundle).length);

        factory.onUnget = () -> {};
        Assert.assertTrue(registry.ungetService(bundle, reference));
        Assert.assertNull(registry.getServicesInUse(bundle));
    }

    @Test
    public void ungetServiceDuringUngetServiceOfTheFactoryReturnsFalse() {
        Factory factory = new Factory();
        ServiceReference reference = registerInSystemBundle(factory);
        registry.getService(bundle, reference);
        List<Boolean> results = new ArrayList<>();
        factory.onUnget = () -> results.add(registry.ungetService(bundle, reference));

        Assert.assertTrue(registry.ungetService(bundle, reference));

        Assert.assertEquals(1, results.size());
        Assert.assertFalse(results.get(0));
    }

    @Test
    public void getServiceOnOtherThreadWaitsForUngetServiceOfTheFactory() throws Exception {
        Factory factory = new Factory();
        ServiceReference reference = registerInSystemBundle(factory);
        Object first = registry.getService(bundle, reference);
        List<Object> services = new ArrayList<>();
        Thread getter = new Thread(() -> services.add(registry.getService(bundle, reference)));
        factory.onUnget =
                () -> {
                    getter.start();
                    awaitBlocked(getter);
                    factory.calls.add("released");
                };

        registry.ungetService(bundle, reference);
        getter.join(10000);

        Assert.assertEquals(Arrays.asList("get", "released", "get"), factory.calls);
        Assert.assertEquals(1, services.size());
        Assert.assertNotNull(services.get(0));
        Assert.assertNotSame(first, services.get(0));
        Assert.assertEquals(1, registry.getServicesInUse(bundle).length);
    }

    @Test
    public void waitingGetServiceReturnsNullAfterTheServiceIsUnregistered() throws Exception {
        Factory factory = new Factory();
        ServiceRegistration registration = context.registerService(RUNNABLE, factory, null);

        assertWaitingGetServiceReturnsNull(factory, registration, registration::unregister);
    }

    @Test
    public void waitingGetServiceReturnsNullAfterTheServicesOfTheUserAreReleased()
            throws Exception {
        Factory factory = new Factory();
        ServiceRegistration registration = context.registerService(RUNNABLE, factory, null);

        assertWaitingGetServiceReturnsNull(
                factory, registration, () -> registry.ungetService(bundle));
    }

    /**
     * Runs an action while a {@code getService} call waits for the release of the service. The call
     * must return {@code null} and must not call the factory.
     */
    private void assertWaitingGetServiceReturnsNull(
            Factory factory, ServiceRegistration registration, Runnable action) throws Exception {
        ServiceReference reference = registration.getReference();
        registry.getService(bundle, reference);
        List<Object> services = new ArrayList<>();
        Thread getter = new Thread(() -> services.add(registry.getService(bundle, reference)));
        factory.onUnget =
                () -> {
                    getter.start();
                    awaitBlocked(getter);
                    action.run();
                };

        registry.ungetService(bundle, reference);
        getter.join(10000);

        Assert.assertEquals(Collections.singletonList("get"), factory.calls);
        Assert.assertEquals(Collections.singletonList(null), services);
    }

    private static void awaitBlocked(Thread thread) {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (thread.getState() != Thread.State.BLOCKED && System.nanoTime() < end) {
            Thread.yield();
        }
    }

    private ServiceRegistration register(ServiceFactory factory) {
        return registry.registerService(bundle, new String[] {RUNNABLE}, factory, null);
    }

    private ServiceReference registerInSystemBundle(ServiceFactory factory) {
        ServiceRegistration registration = context.registerService(RUNNABLE, factory, null);

        return registration.getReference();
    }

    private void onUnregistering(Runnable action) {
        context.addServiceListener(
                event -> {
                    if (event.getType() == ServiceEvent.UNREGISTERING) {
                        action.run();
                    }
                });
    }

    /** Returns whether a different thread can find services before a timeout. */
    private boolean otherThreadCanFindServices() {
        Future<?> find = otherThread.submit(() -> context.getServiceReferences(RUNNABLE, null));
        try {
            find.get(2, TimeUnit.SECONDS);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** A service factory that gives a new {@link Task} for each call. */
    private static class Factory implements ServiceFactory {
        private final List<String> calls = Collections.synchronizedList(new ArrayList<>());
        private Runnable onUnget = () -> {};

        @Override
        public Object getService(Bundle bundle, ServiceRegistration registration) {
            calls.add("get");
            return new Task();
        }

        @Override
        public void ungetService(Bundle bundle, ServiceRegistration registration, Object service) {
            onUnget.run();
        }
    }

    /** A service object. */
    private static class Task implements Runnable {
        @Override
        public void run() {}
    }
}
