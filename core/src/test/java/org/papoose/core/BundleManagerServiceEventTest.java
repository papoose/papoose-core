// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.AllServiceListener;
import org.osgi.framework.BundleContext;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.papoose.core.mock.MockStore;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/** Tests the delivery of service events by {@link BundleManager}. */
public class BundleManagerServiceEventTest {
    private static final String RUNNABLE = Runnable.class.getName();
    private static final String[] TWO_CLASSES = {RUNNABLE, Object.class.getName()};

    private Papoose papoose;
    private BundleContext context;
    private final List<Integer> types = new ArrayList<>();
    private final List<Integer> typesOfAll = new ArrayList<>();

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
        context.addServiceListener(
                new AllServiceListener() {
                    @Override
                    public void serviceChanged(ServiceEvent event) {
                        typesOfAll.add(event.getType());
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

        context.registerService(RUNNABLE, service, null);

        Assert.assertEquals(listOf(ServiceEvent.REGISTERED), types);
    }

    @Test
    public void modifiedEventReachesListenerOnce() {
        Runnable service = () -> {};
        ServiceRegistration registration = context.registerService(RUNNABLE, service, null);
        types.clear();

        registration.setProperties(new Hashtable<String, Object>());

        Assert.assertEquals(listOf(ServiceEvent.MODIFIED), types);
    }

    @Test
    public void registeredEventOfServiceWithTwoClassesReachesEachListenerOnce() {
        Runnable service = () -> {};

        context.registerService(TWO_CLASSES, service, null);

        Assert.assertEquals(listOf(ServiceEvent.REGISTERED), types);
        Assert.assertEquals(listOf(ServiceEvent.REGISTERED), typesOfAll);
    }

    @Test
    public void modifiedEventOfServiceWithTwoClassesReachesEachListenerOnce() {
        Runnable service = () -> {};
        ServiceRegistration registration = context.registerService(TWO_CLASSES, service, null);
        types.clear();
        typesOfAll.clear();

        registration.setProperties(new Hashtable<String, Object>());

        Assert.assertEquals(listOf(ServiceEvent.MODIFIED), types);
        Assert.assertEquals(listOf(ServiceEvent.MODIFIED), typesOfAll);
    }

    @Test
    public void unregisteringEventOfServiceWithTwoClassesReachesEachListenerOnce() {
        Runnable service = () -> {};
        ServiceRegistration registration = context.registerService(TWO_CLASSES, service, null);
        types.clear();
        typesOfAll.clear();

        registration.unregister();

        Assert.assertEquals(listOf(ServiceEvent.UNREGISTERING), types);
        Assert.assertEquals(listOf(ServiceEvent.UNREGISTERING), typesOfAll);
    }

    @Test
    public void listenerAddedAgainDuringTheDeliveryGetsTheEvent() throws Exception {
        List<Integer> readdedTypes = new ArrayList<>();
        ServiceListener readded = event -> readdedTypes.add(event.getType());
        ServiceListener adder = event -> addAgain(readded, "(objectClass=" + RUNNABLE + ")");
        context.addServiceListener(adder);
        context.addServiceListener(readded, "(objectClass=none)");

        context.registerService(RUNNABLE, (Runnable) () -> {}, null);

        Assert.assertEquals(listOf(ServiceEvent.REGISTERED), readdedTypes);
    }

    @Test
    public void listenerAddedAgainDuringTheModifiedDeliveryGetsTheEvent() throws Exception {
        ServiceRegistration registration =
                context.registerService(RUNNABLE, (Runnable) () -> {}, null);
        List<Integer> readdedTypes = new ArrayList<>();
        ServiceListener readded = event -> readdedTypes.add(event.getType());
        ServiceListener adder = event -> addAgain(readded, "(objectClass=" + RUNNABLE + ")");
        context.addServiceListener(adder);
        context.addServiceListener(readded, "(objectClass=none)");

        registration.setProperties(new Hashtable<String, Object>());

        Assert.assertEquals(listOf(ServiceEvent.MODIFIED), readdedTypes);
    }

    @Test
    public void eventReachesEachListenerWhenTheHashCodeOfOneListenerThrows() {
        List<Integer> typesOfThrowing = new ArrayList<>();
        ServiceListener throwing =
                new ServiceListener() {
                    @Override
                    public void serviceChanged(ServiceEvent event) {
                        typesOfThrowing.add(event.getType());
                    }

                    @Override
                    public int hashCode() {
                        throw new IllegalStateException();
                    }
                };
        context.addServiceListener(throwing);

        context.registerService(RUNNABLE, (Runnable) () -> {}, null);

        Assert.assertEquals(listOf(ServiceEvent.REGISTERED), types);
        Assert.assertEquals(listOf(ServiceEvent.REGISTERED), typesOfThrowing);
    }

    @Test
    public void eventReachesListenerWhenOneClassIsAssignable() {
        ServiceEvent event = eventOfServiceAssignableTo(Object.class.getName());

        papoose.getBundleManager().fireServiceEvent(event);

        Assert.assertEquals(listOf(ServiceEvent.REGISTERED), types);
        Assert.assertEquals(listOf(ServiceEvent.REGISTERED), typesOfAll);
    }

    @Test
    public void eventReachesOnlyAllServiceListenerWhenNoClassIsAssignable() {
        ServiceEvent event = eventOfServiceAssignableTo("none");

        papoose.getBundleManager().fireServiceEvent(event);

        Assert.assertTrue(types.isEmpty());
        Assert.assertEquals(listOf(ServiceEvent.REGISTERED), typesOfAll);
    }

    /**
     * Registers a service with two classes and clears the recorded events.
     *
     * @param assignableClass the only class name that the reference of the event is assignable to
     * @return a {@code REGISTERED} event for the service
     */
    private ServiceEvent eventOfServiceAssignableTo(String assignableClass) {
        Runnable service = () -> {};
        ServiceRegistration registration = context.registerService(TWO_CLASSES, service, null);
        ServiceReference delegate = registration.getReference();
        types.clear();
        typesOfAll.clear();

        InvocationHandler handler =
                (proxy, method, arguments) ->
                        "isAssignableTo".equals(method.getName())
                                ? assignableClass.equals(arguments[1])
                                : method.invoke(delegate, arguments);
        ServiceReference reference =
                (ServiceReference)
                        Proxy.newProxyInstance(
                                getClass().getClassLoader(),
                                new Class<?>[] {ServiceReference.class},
                                handler);

        return new ServiceEvent(ServiceEvent.REGISTERED, reference);
    }

    /**
     * Adds a listener of the system bundle again, with a new filter.
     *
     * @param listener the listener
     * @param filter the new filter
     */
    private void addAgain(ServiceListener listener, String filter) {
        try {
            context.addServiceListener(listener, filter);
        } catch (InvalidSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<Integer> listOf(int type) {
        List<Integer> list = new ArrayList<>();
        list.add(type);
        return list;
    }
}
