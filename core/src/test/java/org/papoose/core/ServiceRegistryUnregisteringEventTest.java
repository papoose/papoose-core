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
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.papoose.core.mock.MockStore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/** Tests the release of a service while {@link ServiceRegistry} unregisters the service. */
public class ServiceRegistryUnregisteringEventTest {
    private static final String RUNNABLE = Runnable.class.getName();

    private final List<Boolean> results = new ArrayList<>();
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
    public void listenerReleasesTheService() throws Exception {
        Runnable service = () -> {};
        ServiceRegistration registration = context.registerService(RUNNABLE, service, null);
        ServiceReference reference = registration.getReference();
        context.getService(reference);
        List<Bundle[]> users = new ArrayList<>();
        onUnregistering(
                () -> {
                    results.add(context.ungetService(reference));
                    users.add(reference.getUsingBundles());
                    results.add(context.ungetService(reference));
                });

        registration.unregister();

        Assert.assertEquals(Arrays.asList(true, false), results);
        Assert.assertNull(users.get(0));
        Assert.assertFalse(context.ungetService(reference));
    }

    @Test
    public void listenerReleasesTheFactoryServiceOnce() throws Exception {
        CountingFactory factory = new CountingFactory(() -> {});
        ServiceRegistration registration = context.registerService(RUNNABLE, factory, null);
        ServiceReference reference = registration.getReference();
        context.getService(reference);
        List<Integer> releases = new ArrayList<>();
        onUnregistering(
                () -> {
                    results.add(context.ungetService(reference));
                    releases.add(factory.releases);
                });

        registration.unregister();

        Assert.assertEquals(Collections.singletonList(true), results);
        Assert.assertEquals(Collections.singletonList(1), releases);
        Assert.assertEquals(1, factory.releases);
    }

    @Test
    public void unregisterReleasesTheUsesThatTheListenerKeeps() throws Exception {
        CountingFactory factory = new CountingFactory(() -> {});
        ServiceRegistration registration = context.registerService(RUNNABLE, factory, null);
        ServiceReference reference = registration.getReference();
        context.getService(reference);
        context.getService(reference);
        List<Integer> releases = new ArrayList<>();
        onUnregistering(
                () -> {
                    results.add(context.ungetService(reference));
                    releases.add(factory.releases);
                });

        registration.unregister();

        Assert.assertEquals(Collections.singletonList(true), results);
        Assert.assertEquals(Collections.singletonList(0), releases);
        Assert.assertEquals(1, factory.releases);
    }

    @Test
    public void useCountIsZeroWhenUnregisterCallsTheFactory() throws Exception {
        List<ServiceReference> references = new ArrayList<>();
        CountingFactory factory =
                new CountingFactory(() -> results.add(context.ungetService(references.get(0))));
        ServiceRegistration registration = context.registerService(RUNNABLE, factory, null);
        ServiceReference reference = registration.getReference();
        references.add(reference);
        context.getService(reference);

        registration.unregister();

        Assert.assertEquals(Collections.singletonList(false), results);
        Assert.assertEquals(1, factory.releases);
    }

    private void onUnregistering(Runnable action) {
        context.addServiceListener(
                event -> {
                    if (event.getType() == ServiceEvent.UNREGISTERING) {
                        action.run();
                    }
                });
    }

    /** Counts the {@code ungetService} calls and does an action in each one. */
    private static class CountingFactory implements ServiceFactory {
        private final Runnable onRelease;
        private int releases;

        CountingFactory(Runnable onRelease) {
            this.onRelease = onRelease;
        }

        @Override
        public Object getService(Bundle bundle, ServiceRegistration registration) {
            return (Runnable) () -> {};
        }

        @Override
        public void ungetService(Bundle bundle, ServiceRegistration registration, Object service) {
            releases++;
            onRelease.run();
        }
    }
}
