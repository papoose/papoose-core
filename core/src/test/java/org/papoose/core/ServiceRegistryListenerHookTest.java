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
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.hooks.service.ListenerHook;
import org.osgi.framework.hooks.service.ListenerHook.ListenerInfo;
import org.papoose.core.mock.MockStore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/** Tests the calls of listener hooks by the framework. */
public class ServiceRegistryListenerHookTest {
    private static final String RUNNABLE = Runnable.class.getName();
    private static final String LISTENER_HOOK = ListenerHook.class.getName();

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
    public void removedListenerInfoMatchesTheAddedListenerInfoInAHashSet() {
        Set<Object> added = new HashSet<>();
        List<Collection<?>> removedCalls = new ArrayList<>();
        ListenerHook hook =
                new ListenerHook() {
                    @Override
                    public void added(Collection listeners) {
                        added.addAll(listeners);
                    }

                    @Override
                    public void removed(Collection listeners) {
                        removedCalls.add(new ArrayList<Object>(listeners));
                    }
                };
        context.registerService(LISTENER_HOOK, hook, null);
        int sizeBefore = added.size();
        ServiceListener listener = event -> {};
        context.addServiceListener(listener);
        Assert.assertEquals(sizeBefore + 1, added.size());

        context.removeServiceListener(listener);

        Assert.assertEquals(1, removedCalls.size());
        Collection<?> removed = removedCalls.get(0);
        Assert.assertEquals(1, removed.size());
        Object info = removed.iterator().next();
        Assert.assertTrue(added.contains(info));
        Assert.assertTrue(added.removeAll(removed));
        Assert.assertEquals(sizeBefore, added.size());
    }

    @Test
    public void removedCollectionIsUnmodifiable() {
        List<Class<?>> failures = new ArrayList<>();
        ListenerHook hook =
                new ListenerHook() {
                    @Override
                    public void added(Collection listeners) {}

                    @Override
                    @SuppressWarnings("unchecked")
                    public void removed(Collection listeners) {
                        Object info = listeners.iterator().next();
                        try {
                            listeners.add(info);
                        } catch (UnsupportedOperationException e) {
                            failures.add(e.getClass());
                        }
                        try {
                            listeners.remove(info);
                        } catch (UnsupportedOperationException e) {
                            failures.add(e.getClass());
                        }
                    }
                };
        context.registerService(LISTENER_HOOK, hook, null);
        ServiceListener listener = event -> {};
        context.addServiceListener(listener);

        context.removeServiceListener(listener);

        Assert.assertEquals(
                Arrays.asList(
                        UnsupportedOperationException.class, UnsupportedOperationException.class),
                failures);
    }

    @Test
    public void listenerHookGetsTheExistingListenersAtRegistration() throws Exception {
        context.addServiceListener(event -> {}, "(a=b)");
        AllServiceListener allListener = event -> {};
        context.addServiceListener(allListener);
        RecordingHook hook = new RecordingHook();

        context.registerService(LISTENER_HOOK, hook, null);

        Assert.assertEquals(Arrays.asList("added"), hook.kinds);
        List<ListenerInfo> infos = hook.calls.get(0);
        int withFilter = 0;
        int withoutFilter = 0;
        for (ListenerInfo info : infos) {
            if (info.getBundleContext() != context) {
                continue;
            }
            Assert.assertFalse(info.isRemoved());
            if ("(a=b)".equals(info.getFilter())) {
                withFilter++;
            } else if (info.getFilter() == null) {
                withoutFilter++;
            }
        }
        Assert.assertEquals(1, withFilter);
        Assert.assertEquals(1, withoutFilter);
    }

    @Test
    public void eachListenerRegistrationIsReportedWithANewUnequalListenerInfo() throws Exception {
        RecordingHook hook = new RecordingHook();
        context.registerService(LISTENER_HOOK, hook, null);
        List<ListenerInfo> initial = hook.calls.get(0);
        hook.clear();

        context.addServiceListener(event -> {}, "(x=y)");
        context.addServiceListener(event -> {});

        Assert.assertEquals(Arrays.asList("added", "added"), hook.kinds);
        Assert.assertEquals(1, hook.calls.get(0).size());
        Assert.assertEquals(1, hook.calls.get(1).size());
        ListenerInfo first = hook.calls.get(0).get(0);
        ListenerInfo second = hook.calls.get(1).get(0);
        Assert.assertNotSame(first, second);
        Assert.assertNotEquals(first, second);
        Assert.assertNotEquals(second, first);
        Assert.assertFalse(initial.contains(first));
        Assert.assertFalse(initial.contains(second));
        Assert.assertSame(context, first.getBundleContext());
        Assert.assertSame(context, second.getBundleContext());
        Assert.assertEquals("(x=y)", first.getFilter());
        Assert.assertNull(second.getFilter());
    }

    @Test
    public void addedCollectionIsUnmodifiable() {
        List<Class<?>> failures = new ArrayList<>();
        boolean[] registered = new boolean[1];
        ListenerHook hook =
                new ListenerHook() {
                    @Override
                    @SuppressWarnings("unchecked")
                    public void added(Collection listeners) {
                        if (!registered[0]) {
                            return;
                        }
                        Object info = listeners.iterator().next();
                        try {
                            listeners.add(info);
                        } catch (UnsupportedOperationException e) {
                            failures.add(e.getClass());
                        }
                        try {
                            listeners.remove(info);
                        } catch (UnsupportedOperationException e) {
                            failures.add(e.getClass());
                        }
                    }

                    @Override
                    public void removed(Collection listeners) {}
                };
        context.registerService(LISTENER_HOOK, hook, null);
        registered[0] = true;

        context.addServiceListener(event -> {});

        Assert.assertEquals(
                Arrays.asList(
                        UnsupportedOperationException.class, UnsupportedOperationException.class),
                failures);
    }

    @Test
    public void listenerHookRegisteredAsServiceFactoryIsCalled() {
        List<String> factoryCalls = new ArrayList<>();
        List<Bundle[]> users = new ArrayList<>();
        RecordingHook hook = new RecordingHook();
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
        ServiceRegistration registration = context.registerService(LISTENER_HOOK, factory, null);
        hook.clear();

        context.addServiceListener(event -> {});

        Assert.assertEquals(Arrays.asList("added"), hook.kinds);
        Assert.assertEquals(1, users.size());
        Assert.assertArrayEquals(new Bundle[] {context.getBundle()}, users.get(0));

        registration.unregister();

        Assert.assertEquals(Arrays.asList("get", "unget"), factoryCalls);
    }

    @Test
    public void listenerHooksAreCalledInRegistrationOrder() {
        List<String> calls = new ArrayList<>();
        registerHook(0, recordingAddedHook(calls, "A"));
        registerHook(Integer.MAX_VALUE, recordingAddedHook(calls, "B"));
        calls.clear();

        context.addServiceListener(event -> {});

        Assert.assertEquals(Arrays.asList("A", "B"), calls);
    }

    @Test
    public void listenerHookExceptionDoesNotStopTheRegistration() {
        ListenerHook failing =
                new ListenerHook() {
                    @Override
                    public void added(Collection listeners) {
                        throw new IllegalStateException();
                    }

                    @Override
                    public void removed(Collection listeners) {}
                };
        registerHook(0, failing);
        RecordingHook second = new RecordingHook();
        registerHook(0, second);
        second.clear();
        List<ServiceEvent> events = new ArrayList<>();

        context.addServiceListener(events::add);

        Assert.assertEquals(Arrays.asList("added"), second.kinds);
        context.registerService(RUNNABLE, runnable(), null);
        Assert.assertEquals(1, events.size());
        Assert.assertEquals(ServiceEvent.REGISTERED, events.get(0).getType());
    }

    @Test
    public void sameListenerRegisteredAgainIsRemovedBeforeItIsAdded() throws Exception {
        assertReplaceSequence("(bar=foo)");
        assertReplaceSequence(null);
    }

    @Test
    public void sameListenerRegisteredAgainUsesOnlyTheNewFilter() throws Exception {
        List<ServiceEvent> events = new ArrayList<>();
        ServiceListener listener = events::add;
        context.addServiceListener(listener, "(name=a)");
        context.addServiceListener(listener, "(name=b)");

        Hashtable<String, Object> a = new Hashtable<>();
        a.put("name", "a");
        context.registerService(RUNNABLE, runnable(), a);
        Assert.assertEquals(new ArrayList<ServiceEvent>(), events);

        Hashtable<String, Object> b = new Hashtable<>();
        b.put("name", "b");
        context.registerService(RUNNABLE, runnable(), b);
        Assert.assertEquals(1, events.size());
        Assert.assertEquals(ServiceEvent.REGISTERED, events.get(0).getType());
    }

    @Test
    public void secondRemoveOfAListenerDoesNotCallTheHook() {
        RecordingHook hook = new RecordingHook();
        context.registerService(LISTENER_HOOK, hook, null);
        ServiceListener listener = event -> {};
        context.addServiceListener(listener);
        hook.clear();

        context.removeServiceListener(listener);
        context.removeServiceListener(listener);

        Assert.assertEquals(Arrays.asList("removed"), hook.kinds);
    }

    @Test
    public void listenerAddedAgainHasADifferentUnequalListenerInfo() throws Exception {
        RecordingHook hook = new RecordingHook();
        context.registerService(LISTENER_HOOK, hook, null);
        hook.clear();
        ServiceListener listener = event -> {};

        context.addServiceListener(listener, "(a=b)");
        context.addServiceListener(listener, "(a=b)");
        context.removeServiceListener(listener);
        context.addServiceListener(listener, "(a=b)");

        Assert.assertEquals(
                Arrays.asList("added", "removed", "added", "removed", "added"), hook.kinds);
        ListenerInfo first = hook.calls.get(0).get(0);
        ListenerInfo second = hook.calls.get(2).get(0);
        ListenerInfo third = hook.calls.get(4).get(0);
        Assert.assertNotSame(first, second);
        Assert.assertFalse(first.equals(second));
        Assert.assertFalse(second.equals(first));
        Assert.assertFalse(third.equals(first));
        Assert.assertFalse(third.equals(second));
        Assert.assertFalse(first.equals(third));
        Assert.assertFalse(second.equals(third));
    }

    @Test
    public void isRemovedBecomesTrueAfterRemoveServiceListener() {
        List<Boolean> addedFlags = new ArrayList<>();
        List<Boolean> removedFlags = new ArrayList<>();
        List<ListenerInfo> infos = new ArrayList<>();
        boolean[] registered = new boolean[1];
        ListenerHook hook =
                new ListenerHook() {
                    @Override
                    public void added(Collection listeners) {
                        if (!registered[0]) {
                            return;
                        }
                        ListenerInfo info = (ListenerInfo) listeners.iterator().next();
                        infos.add(info);
                        addedFlags.add(info.isRemoved());
                    }

                    @Override
                    public void removed(Collection listeners) {
                        ListenerInfo info = (ListenerInfo) listeners.iterator().next();
                        removedFlags.add(info.isRemoved());
                    }
                };
        context.registerService(LISTENER_HOOK, hook, null);
        registered[0] = true;
        ServiceListener listener = event -> {};

        context.addServiceListener(listener);
        ListenerInfo first = infos.get(0);
        Assert.assertFalse(first.isRemoved());

        context.removeServiceListener(listener);
        Assert.assertTrue(first.isRemoved());

        context.addServiceListener(listener);
        Assert.assertTrue(first.isRemoved());
        ListenerInfo second = infos.get(1);
        Assert.assertNotSame(first, second);
        Assert.assertFalse(second.isRemoved());
        Assert.assertEquals(Arrays.asList(false, false), addedFlags);
        Assert.assertEquals(Arrays.asList(true), removedFlags);
    }

    @Test
    public void isRemovedIsTrueForTheReplacedRegistration() throws Exception {
        List<Boolean> removedFlags = new ArrayList<>();
        RecordingHook hook =
                new RecordingHook() {
                    @Override
                    public void removed(Collection listeners) {
                        ListenerInfo info = (ListenerInfo) listeners.iterator().next();
                        removedFlags.add(info.isRemoved());
                        super.removed(listeners);
                    }
                };
        context.registerService(LISTENER_HOOK, hook, null);
        hook.clear();
        ServiceListener listener = event -> {};

        context.addServiceListener(listener, "(a=1)");
        context.addServiceListener(listener, "(a=2)");

        Assert.assertEquals(Arrays.asList("added", "removed", "added"), hook.kinds);
        Assert.assertEquals(Arrays.asList(true), removedFlags);
        ListenerInfo second = hook.calls.get(2).get(0);
        Assert.assertFalse(second.isRemoved());
    }

    @Test
    public void isRemovedIsTrueAfterTheListenersOfTheBundleAreCleared() {
        RecordingHook hook = new RecordingHook();
        context.registerService(LISTENER_HOOK, hook, null);
        ServiceListener listener = event -> {};
        AllServiceListener allListener = event -> {};
        context.addServiceListener(listener);
        context.addServiceListener(allListener);
        ListenerInfo listenerInfo = hook.calls.get(1).get(0);
        ListenerInfo allListenerInfo = hook.calls.get(2).get(0);
        hook.clear();

        papoose.getBundleManager().getBundle(0).clearListeners();

        Assert.assertEquals(Arrays.asList("removed"), hook.kinds);
        List<ListenerInfo> removed = hook.calls.get(0);
        Assert.assertTrue(removed.contains(listenerInfo));
        Assert.assertTrue(removed.contains(allListenerInfo));
        for (ListenerInfo info : removed) {
            Assert.assertTrue(info.isRemoved());
        }
    }

    @Test
    public void newListenerHookGetsAListenerAddedDuringItsRegistrationOneTime() throws Exception {
        String filter = "(added=during)";
        ServiceListener late = event -> {};
        ServiceListener trigger =
                event -> {
                    ServiceReference reference = event.getServiceReference();
                    String[] classes = (String[]) reference.getProperty(Constants.OBJECTCLASS);
                    if (Arrays.asList(classes).contains(LISTENER_HOOK)) {
                        try {
                            context.addServiceListener(late, filter);
                        } catch (InvalidSyntaxException e) {
                            throw new IllegalStateException(e);
                        }
                    }
                };
        context.addServiceListener(trigger);
        RecordingHook hook = new RecordingHook();

        context.registerService(LISTENER_HOOK, hook, null);

        int count = 0;
        for (List<ListenerInfo> call : hook.calls) {
            for (ListenerInfo info : call) {
                if (filter.equals(info.getFilter())) {
                    count++;
                }
            }
        }
        Assert.assertEquals(1, count);
    }

    private void assertReplaceSequence(String secondFilter) throws Exception {
        RecordingHook hook = new RecordingHook();
        ServiceRegistration registration = context.registerService(LISTENER_HOOK, hook, null);
        hook.clear();
        ServiceListener listener = event -> {};

        context.addServiceListener(listener, "(foo=bar)");
        context.addServiceListener(listener, secondFilter);

        Assert.assertEquals(Arrays.asList("added", "removed", "added"), hook.kinds);
        ListenerInfo first = hook.calls.get(0).get(0);
        Assert.assertSame(first, hook.calls.get(1).get(0));
        ListenerInfo second = hook.calls.get(2).get(0);
        Assert.assertEquals("(foo=bar)", first.getFilter());
        Assert.assertEquals(secondFilter, second.getFilter());

        context.removeServiceListener(listener);
        registration.unregister();
    }

    private ServiceRegistration registerHook(int ranking, ListenerHook hook) {
        Hashtable<String, Object> properties = new Hashtable<>();
        properties.put(Constants.SERVICE_RANKING, ranking);

        return context.registerService(LISTENER_HOOK, hook, properties);
    }

    private static ListenerHook recordingAddedHook(List<String> calls, String name) {
        return new ListenerHook() {
            @Override
            public void added(Collection listeners) {
                calls.add(name);
            }

            @Override
            public void removed(Collection listeners) {}
        };
    }

    private static Runnable runnable() {
        return () -> {};
    }

    /** A listener hook that records the kind and the listener infos of each call. */
    private static class RecordingHook implements ListenerHook {
        final List<String> kinds = new ArrayList<>();
        final List<List<ListenerInfo>> calls = new ArrayList<>();

        @Override
        public void added(Collection listeners) {
            record("added", listeners);
        }

        @Override
        public void removed(Collection listeners) {
            record("removed", listeners);
        }

        void clear() {
            kinds.clear();
            calls.clear();
        }

        private void record(String kind, Collection<?> listeners) {
            List<ListenerInfo> infos = new ArrayList<>();
            for (Object listener : listeners) {
                infos.add((ListenerInfo) listener);
            }
            kinds.add(kind);
            calls.add(infos);
        }
    }
}
