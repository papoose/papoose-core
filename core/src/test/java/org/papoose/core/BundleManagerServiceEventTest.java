// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceRegistration;
import org.papoose.core.mock.MockStore;

import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/** Tests the delivery of service events by {@link BundleManager}. */
public class BundleManagerServiceEventTest {
    private Papoose papoose;
    private BundleContext context;
    private final List<Integer> types = new ArrayList<>();

    @Before
    public void setUp() throws Exception {
        papoose =
                new Papoose(new MockStore(), new ScheduledThreadPoolExecutor(1), new Properties());
        papoose.start();

        context = papoose.getSystemBundleContext();
        context.addServiceListener(
                new ServiceListener() {
                    @Override
                    public void serviceChanged(ServiceEvent event) {
                        types.add(event.getType());
                    }
                });
    }

    @After
    public void tearDown() throws Exception {
        papoose.stop();
        papoose.waitForStop(0);
    }

    @Test
    public void registeredEventReachesListenerOnce() {
        Runnable service = () -> {};

        context.registerService(Runnable.class.getName(), service, null);

        Assert.assertEquals(listOf(ServiceEvent.REGISTERED), types);
    }

    @Test
    public void modifiedEventReachesListenerOnce() {
        Runnable service = () -> {};
        ServiceRegistration registration =
                context.registerService(Runnable.class.getName(), service, null);
        types.clear();

        registration.setProperties(new Hashtable<String, Object>());

        Assert.assertEquals(listOf(ServiceEvent.MODIFIED), types);
    }

    private static List<Integer> listOf(int type) {
        List<Integer> list = new ArrayList<>();
        list.add(type);
        return list;
    }
}
