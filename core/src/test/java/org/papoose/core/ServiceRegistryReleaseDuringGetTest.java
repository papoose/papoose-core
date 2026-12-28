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
import org.papoose.core.mock.MockStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/** Tests {@link ServiceRegistry} when the use of a service ends while its factory runs. */
public class ServiceRegistryReleaseDuringGetTest {
    private static final String RUNNABLE = Runnable.class.getName();

    private final RecordingFactory factory = new RecordingFactory();
    private Papoose papoose;
    private BundleContext context;
    private ServiceRegistration registration;
    private ServiceReference reference;

    @Before
    public void setUp() throws Exception {
        papoose =
                new Papoose(new MockStore(), new ScheduledThreadPoolExecutor(1), new Properties());
        papoose.start();

        context = papoose.getSystemBundleContext();
        registration = context.registerService(RUNNABLE, factory, null);
        reference = registration.getReference();
    }

    @After
    public void tearDown() throws Exception {
        papoose.stop();
        papoose.waitForStop(0);
    }

    @Test
    public void factoryUnregistersTheService() throws Exception {
        factory.onGet = () -> registration.unregister();

        Assert.assertNull(context.getService(reference));

        Assert.assertEquals(1, factory.created.size());
        Assert.assertEquals(factory.created, factory.released);
    }

    @Test
    public void otherThreadUnregistersTheService() throws Exception {
        factory.onGet =
                () -> {
                    Thread other = new Thread(registration::unregister);
                    other.start();
                    try {
                        other.join(10_000);
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    }
                    Assert.assertFalse(other.isAlive());
                };

        Assert.assertNull(context.getService(reference));

        Assert.assertEquals(1, factory.created.size());
        Assert.assertEquals(factory.created, factory.released);
    }

    @Test
    public void servicesOfTheBundleAreReleased() throws Exception {
        BundleController bundle = (BundleController) context.getBundle();
        factory.onGet = () -> papoose.getServiceRegistry().ungetService(bundle);

        Assert.assertNull(context.getService(reference));

        Assert.assertEquals(1, factory.created.size());
        Assert.assertEquals(factory.created, factory.released);
        Assert.assertNull(reference.getUsingBundles());

        factory.onGet = () -> {};
        Object service = context.getService(reference);

        Assert.assertSame(factory.created.get(1), service);
        Assert.assertEquals(Collections.singletonList(factory.created.get(0)), factory.released);
    }

    /** Does an action in each {@code getService} call, and records the service objects. */
    private static class RecordingFactory implements ServiceFactory {
        private final List<Object> created = new ArrayList<>();
        private final List<Object> released = new ArrayList<>();
        private Runnable onGet = () -> {};

        @Override
        public Object getService(Bundle bundle, ServiceRegistration registration) {
            onGet.run();
            Runnable service = new RecordedService();
            created.add(service);

            return service;
        }

        @Override
        public void ungetService(Bundle bundle, ServiceRegistration registration, Object service) {
            released.add(service);
        }
    }

    /** A service object with its own identity. */
    private static class RecordedService implements Runnable {
        @Override
        public void run() {}
    }
}
