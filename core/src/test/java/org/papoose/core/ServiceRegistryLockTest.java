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

    private ServiceRegistration register(ServiceFactory factory) {
        return registry.registerService(bundle, new String[] {RUNNABLE}, factory, null);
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

    /** A service factory that gives a new {@link Runnable} for each call. */
    private static class Factory implements ServiceFactory {
        @Override
        public Object getService(Bundle bundle, ServiceRegistration registration) {
            return (Runnable) () -> {};
        }

        @Override
        public void ungetService(Bundle bundle, ServiceRegistration registration, Object service) {}
    }
}
