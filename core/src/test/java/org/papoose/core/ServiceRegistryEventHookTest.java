// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.AllServiceListener;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.hooks.service.EventHook;
import org.osgi.framework.hooks.service.FindHook;
import org.osgi.framework.hooks.service.ListenerHook;
import org.papoose.core.mock.MockStore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Hashtable;
import java.util.Iterator;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/** Tests the calls of event hooks by the framework. */
public class ServiceRegistryEventHookTest {
    private static final String RUNNABLE = Runnable.class.getName();
    private static final String EVENT_HOOK = EventHook.class.getName();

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
    public void eventHookServiceGetsTheEventAndTheListenerContexts() {
        List<ServiceEvent> listenerEvents = new ArrayList<>();
        context.addServiceListener(listenerEvents::add);
        List<ServiceEvent> events = new ArrayList<>();
        List<List<Object>> contexts = new ArrayList<>();
        registerHook(
                0,
                (event, hookContexts) -> {
                    events.add(event);
                    List<Object> copy = new ArrayList<>();
                    for (Object hookContext : hookContexts) {
                        copy.add(hookContext);
                    }
                    contexts.add(copy);
                });

        ServiceRegistration registration = context.registerService(RUNNABLE, runnable(), null);

        Assert.assertEquals(1, events.size());
        Assert.assertEquals(ServiceEvent.REGISTERED, events.get(0).getType());
        Assert.assertEquals(registration.getReference(), events.get(0).getServiceReference());
        Assert.assertTrue(contexts.get(0).contains(context));
    }

    @Test
    public void eventHookRegisteredAsServiceFactoryIsCalled() {
        List<String> factoryCalls = new ArrayList<>();
        List<Bundle[]> users = new ArrayList<>();
        List<ServiceEvent> events = new ArrayList<>();
        EventHook hook = (event, hookContexts) -> events.add(event);
        ServiceFactory factory =
                new ServiceFactory() {
                    @Override
                    public Object getService(Bundle bundle, ServiceRegistration registration) {
                        factoryCalls.add("get");
                        Assert.assertSame(context.getBundle(), bundle);
                        ServiceReference reference = registration.getReference();
                        users.add(reference.getUsingBundles());
                        return hook;
                    }

                    @Override
                    public void ungetService(
                            Bundle bundle, ServiceRegistration registration, Object service) {
                        factoryCalls.add("unget");
                    }
                };
        ServiceRegistration hookRegistration = context.registerService(EVENT_HOOK, factory, null);

        context.registerService(RUNNABLE, runnable(), null);

        Assert.assertEquals(1, events.size());
        Assert.assertEquals(1, users.size());
        Assert.assertArrayEquals(new Bundle[] {context.getBundle()}, users.get(0));

        hookRegistration.unregister();

        Assert.assertEquals(Arrays.asList("get", "unget"), factoryCalls);
    }

    @Test
    public void eventHookIsCalledForRegisteredModifiedAndUnregisteringEvents() {
        List<ServiceEvent> events = new ArrayList<>();
        registerHook(0, (event, hookContexts) -> events.add(event));

        ServiceRegistration registration = context.registerService(RUNNABLE, runnable(), null);
        Hashtable<String, Object> properties = new Hashtable<>();
        properties.put("a", "b");
        registration.setProperties(properties);
        ServiceReference reference = registration.getReference();
        registration.unregister();

        List<Integer> types = new ArrayList<>();
        for (ServiceEvent event : events) {
            types.add(event.getType());
            Assert.assertEquals(reference, event.getServiceReference());
        }
        Assert.assertEquals(
                Arrays.asList(
                        ServiceEvent.REGISTERED, ServiceEvent.MODIFIED, ServiceEvent.UNREGISTERING),
                types);
    }

    @Test
    public void eventHooksAreCalledInReverseReferenceOrder() {
        List<Integer> calls = new ArrayList<>();
        registerHook(Integer.MIN_VALUE, (event, hookContexts) -> calls.add(1));
        registerHook(Integer.MAX_VALUE, (event, hookContexts) -> calls.add(2));
        registerHook(Integer.MAX_VALUE, (event, hookContexts) -> calls.add(3));
        registerHook(Integer.MAX_VALUE, (event, hookContexts) -> calls.add(4));

        context.registerService(RUNNABLE, runnable(), null);

        Assert.assertEquals(Arrays.asList(2, 3, 4, 1), calls);
    }

    @Test
    public void eventHookGetsNoEventsOfHookServices() {
        List<ServiceReference> references = new ArrayList<>();
        registerHook(0, (event, hookContexts) -> references.add(event.getServiceReference()));

        EventHook eventHook = (event, hookContexts) -> {};
        FindHook findHook = (hookContext, name, filter, allServices, found) -> {};
        ListenerHook listenerHook =
                new ListenerHook() {
                    @Override
                    public void added(Collection listeners) {}

                    @Override
                    public void removed(Collection listeners) {}
                };
        context.registerService(EVENT_HOOK, eventHook, null).unregister();
        context.registerService(FindHook.class.getName(), findHook, null).unregister();
        context.registerService(ListenerHook.class.getName(), listenerHook, null).unregister();
        ServiceRegistration registration = context.registerService(RUNNABLE, runnable(), null);

        Assert.assertEquals(Collections.singletonList(registration.getReference()), references);
    }

    @Test
    public void eventHookExceptionDoesNotStopTheHooksOrTheDelivery() {
        List<ServiceEvent> listenerEvents = new ArrayList<>();
        List<Integer> calls = new ArrayList<>();
        registerHook(
                Integer.MAX_VALUE,
                (event, hookContexts) -> {
                    throw new IllegalStateException();
                });
        registerHook(0, (event, hookContexts) -> calls.add(1));
        context.addServiceListener(listenerEvents::add);

        ServiceRegistration registration = context.registerService(RUNNABLE, runnable(), null);

        Assert.assertNotNull(registration);
        Assert.assertEquals(Arrays.asList(1), calls);
        Assert.assertEquals(1, listenerEvents.size());
        Assert.assertEquals(ServiceEvent.REGISTERED, listenerEvents.get(0).getType());
    }

    @Test
    public void eventHookIsCalledWhenNoListenerIsRegistered() {
        List<Integer> sizes = new ArrayList<>();
        List<Integer> types = new ArrayList<>();
        registerHook(
                0,
                (event, hookContexts) -> {
                    types.add(event.getType());
                    sizes.add(hookContexts.size());
                });

        context.registerService(RUNNABLE, runnable(), null);

        Assert.assertEquals(Arrays.asList(ServiceEvent.REGISTERED), types);
        Assert.assertEquals(Arrays.asList(0), sizes);
    }

    @Test
    public void eventHookCanRemoveAContextWithCollectionRemove() {
        List<ServiceEvent> listenerEvents = new ArrayList<>();
        List<Boolean> results = new ArrayList<>();
        registerHook(0, (event, hookContexts) -> results.add(hookContexts.remove(context)));
        context.addServiceListener(listenerEvents::add);

        context.registerService(RUNNABLE, runnable(), null);

        Assert.assertEquals(Arrays.asList(true), results);
        Assert.assertEquals(new ArrayList<ServiceEvent>(), listenerEvents);
    }

    @Test
    public void eventHookCanRemoveAContextWithIteratorRemove() {
        List<ServiceEvent> listenerEvents = new ArrayList<>();
        registerHook(
                0,
                (event, hookContexts) -> {
                    Iterator<?> iterator = hookContexts.iterator();
                    while (iterator.hasNext()) {
                        iterator.next();
                        iterator.remove();
                    }
                });
        context.addServiceListener(listenerEvents::add);

        context.registerService(RUNNABLE, runnable(), null);

        Assert.assertEquals(new ArrayList<ServiceEvent>(), listenerEvents);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void eventHookCannotAddToTheContexts() {
        context.addServiceListener(event -> {});
        List<Class<?>> failures = new ArrayList<>();
        registerHook(
                0,
                (event, hookContexts) -> {
                    try {
                        hookContexts.add(context);
                    } catch (UnsupportedOperationException e) {
                        failures.add(e.getClass());
                    }
                    try {
                        hookContexts.addAll(Collections.singletonList(context));
                    } catch (UnsupportedOperationException e) {
                        failures.add(e.getClass());
                    }
                });

        context.registerService(RUNNABLE, runnable(), null);

        Assert.assertEquals(
                Arrays.asList(
                        UnsupportedOperationException.class, UnsupportedOperationException.class),
                failures);
    }

    @Test
    public void removedContextGetsNoServiceEvent() {
        List<ServiceEvent> listenerEvents = new ArrayList<>();
        ServiceListener listener = listenerEvents::add;
        AllServiceListener allListener = listenerEvents::add;
        int[] calls = new int[1];
        registerHook(
                0,
                (event, hookContexts) -> {
                    calls[0]++;
                    hookContexts.clear();
                });
        context.addServiceListener(listener);
        context.addServiceListener(allListener);

        ServiceRegistration registration = context.registerService(RUNNABLE, runnable(), null);
        registration.setProperties(new Hashtable<String, Object>());
        registration.unregister();

        Assert.assertEquals(3, calls[0]);
        Assert.assertEquals(new ArrayList<ServiceEvent>(), listenerEvents);
    }

    @Test
    public void eventHookThatRemovesNothingKeepsTheDelivery() {
        List<ServiceEvent> listenerEvents = new ArrayList<>();
        int[] calls = new int[1];
        registerHook(0, (event, hookContexts) -> calls[0]++);
        context.addServiceListener(listenerEvents::add);

        context.registerService(RUNNABLE, runnable(), null);

        Assert.assertEquals(1, calls[0]);
        Assert.assertEquals(1, listenerEvents.size());
        Assert.assertEquals(ServiceEvent.REGISTERED, listenerEvents.get(0).getType());
    }

    @Test
    public void eventsAreDeliveredAgainAfterTheEventHookIsUnregistered() {
        int[] calls = new int[1];
        ServiceRegistration hookRegistration =
                registerHook(
                        0,
                        (event, hookContexts) -> {
                            calls[0]++;
                            hookContexts.clear();
                        });
        List<ServiceEvent> listenerEvents = new ArrayList<>();
        context.addServiceListener(listenerEvents::add);
        ServiceRegistration registration = context.registerService(RUNNABLE, runnable(), null);
        Assert.assertEquals(new ArrayList<ServiceEvent>(), listenerEvents);
        hookRegistration.unregister();
        listenerEvents.clear();

        registration.setProperties(new Hashtable<String, Object>());

        Assert.assertEquals(1, calls[0]);
        Assert.assertEquals(1, listenerEvents.size());
        Assert.assertEquals(ServiceEvent.MODIFIED, listenerEvents.get(0).getType());
    }

    private ServiceRegistration registerHook(int ranking, EventHook hook) {
        Hashtable<String, Object> properties = new Hashtable<>();
        properties.put(Constants.SERVICE_RANKING, ranking);

        return context.registerService(EVENT_HOOK, hook, properties);
    }

    private static Runnable runnable() {
        return () -> {};
    }
}
