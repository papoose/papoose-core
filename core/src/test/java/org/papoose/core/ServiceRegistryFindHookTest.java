// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.hooks.service.FindHook;
import org.papoose.core.mock.MockStore;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Hashtable;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Tests the calls of find hooks by {@link ServiceRegistry}. */
public class ServiceRegistryFindHookTest {
    private static final String RUNNABLE = Runnable.class.getName();
    private static final String FIND_HOOK = FindHook.class.getName();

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
    public void findHooksAreCalledInReverseReferenceOrder() throws Exception {
        List<Integer> calls = new ArrayList<>();
        registerHook(Integer.MIN_VALUE, recordingHook(calls, 1));
        registerHook(Integer.MAX_VALUE, recordingHook(calls, 2));
        registerHook(Integer.MAX_VALUE, recordingHook(calls, 3));
        registerHook(Integer.MAX_VALUE, recordingHook(calls, 4));

        context.getServiceReferences(RUNNABLE, null);

        Assert.assertEquals(Arrays.asList(2, 3, 4, 1), calls);
    }

    @Test
    public void findHookWithNonIntegerRankingHasRankingZero() throws Exception {
        List<Integer> calls = new ArrayList<>();
        registerHook(3, recordingHook(calls, 1));
        ServiceRegistration registration = registerHook(0, recordingHook(calls, 2));
        Hashtable<String, Object> properties = new Hashtable<>();
        properties.put(Constants.SERVICE_RANKING, "5");
        registration.setProperties(properties);

        context.getServiceReferences(RUNNABLE, null);
        context.getAllServiceReferences(RUNNABLE, null);
        context.getServiceReference(RUNNABLE);

        Assert.assertEquals(Arrays.asList(1, 2, 1, 2, 1, 2), calls);
    }

    @Test
    public void findHookRemovalShrinksTheResultOfEachFindMethod() throws Exception {
        Runnable service = () -> {};
        ServiceRegistration registration = context.registerService(RUNNABLE, service, null);
        registerHook(0, (hookContext, name, filter, allServices, references) -> references.clear());

        Assert.assertNull(context.getServiceReferences(RUNNABLE, null));
        Assert.assertNull(context.getAllServiceReferences(RUNNABLE, null));
        Assert.assertNull(context.getServiceReference(RUNNABLE));

        registration.unregister();
    }

    @Test
    public void findHookGetsTheCallingContextAndTheAllServicesFlag() throws Exception {
        List<Boolean> flags = new ArrayList<>();
        List<BundleContext> contexts = new ArrayList<>();
        registerHook(
                0,
                (hookContext, name, filter, allServices, references) -> {
                    contexts.add(hookContext);
                    flags.add(allServices);
                });

        context.getServiceReferences(RUNNABLE, null);
        context.getAllServiceReferences(RUNNABLE, null);
        context.getServiceReference(RUNNABLE);

        Assert.assertEquals(Arrays.asList(false, true, false), flags);
        Assert.assertEquals(Arrays.asList(context, context, context), contexts);
    }

    @Test
    public void findHookCannotAddToTheResult() throws Exception {
        context.registerService(RUNNABLE, (Runnable) () -> {}, null);
        List<Class<?>> failures = new ArrayList<>();
        registerHook(
                0,
                (hookContext, name, filter, allServices, references) -> {
                    try {
                        references.add(null);
                    } catch (UnsupportedOperationException e) {
                        failures.add(e.getClass());
                    }
                    try {
                        references.addAll(new ArrayList<>());
                    } catch (UnsupportedOperationException e) {
                        failures.add(e.getClass());
                    }
                });

        context.getServiceReferences(RUNNABLE, null);

        Assert.assertEquals(
                Arrays.asList(
                        UnsupportedOperationException.class, UnsupportedOperationException.class),
                failures);
    }

    @Test
    public void findHookRegisteredAsServiceFactoryIsCalled() throws Exception {
        List<Integer> calls = new ArrayList<>();
        FindHook hook = recordingHook(calls, 1);
        ServiceFactory factory =
                new ServiceFactory() {
                    @Override
                    public Object getService(Bundle bundle, ServiceRegistration registration) {
                        return hook;
                    }

                    @Override
                    public void ungetService(
                            Bundle bundle, ServiceRegistration registration, Object service) {}
                };
        context.registerService(FIND_HOOK, factory, null);

        context.getServiceReferences(RUNNABLE, null);

        Assert.assertEquals(Arrays.asList(1), calls);
    }

    @Test
    public void findHookExceptionDoesNotStopTheFind() throws Exception {
        Runnable service = () -> {};
        context.registerService(RUNNABLE, service, null);
        List<Integer> calls = new ArrayList<>();
        registerHook(
                Integer.MAX_VALUE,
                (hookContext, name, filter, allServices, references) -> {
                    throw new IllegalStateException();
                });
        registerHook(0, recordingHook(calls, 1));

        ServiceReference[] references = context.getServiceReferences(RUNNABLE, null);

        Assert.assertEquals(1, references.length);
        Assert.assertEquals(Arrays.asList(1), calls);
    }

    @Test
    public void findHookErrorDoesNotStopTheFind() throws Exception {
        Runnable service = () -> {};
        context.registerService(RUNNABLE, service, null);
        List<Integer> calls = new ArrayList<>();
        registerHook(
                Integer.MAX_VALUE,
                (hookContext, name, filter, allServices, references) -> {
                    throw new NoClassDefFoundError();
                });
        registerHook(0, recordingHook(calls, 1));

        ServiceReference[] references = context.getServiceReferences(RUNNABLE, null);
        ServiceReference[] allReferences = context.getAllServiceReferences(RUNNABLE, null);
        ServiceReference reference = context.getServiceReference(RUNNABLE);

        Assert.assertEquals(1, references.length);
        Assert.assertEquals(1, allReferences.length);
        Assert.assertNotNull(reference);
        Assert.assertEquals(Arrays.asList(1, 1, 1), calls);
    }

    @Test
    public void findHookVirtualMachineErrorGoesToTheCaller() throws Exception {
        List<Integer> calls = new ArrayList<>();
        registerHook(
                Integer.MAX_VALUE,
                (hookContext, name, filter, allServices, references) -> {
                    throw new OutOfMemoryError();
                });
        registerHook(0, recordingHook(calls, 1));

        try {
            context.getServiceReferences(RUNNABLE, null);
            Assert.fail("The find did not throw the error of the hook");
        } catch (OutOfMemoryError expected) {
            Assert.assertEquals(new ArrayList<Integer>(), calls);
        }
    }

    @Test
    public void findHookExceptionSendsNoFrameworkEvent() throws Exception {
        List<FrameworkEvent> events = new ArrayList<>();
        CountDownLatch sentinel = new CountDownLatch(1);
        context.addFrameworkListener(
                event -> {
                    if (event.getType() == FrameworkEvent.INFO) {
                        sentinel.countDown();
                    } else {
                        events.add(event);
                    }
                });
        registerHook(
                0,
                (hookContext, name, filter, allServices, references) -> {
                    throw new IllegalStateException();
                });

        context.getServiceReferences(RUNNABLE, null);

        Bundle systemBundle = context.getBundle();
        papoose.getBundleManager()
                .fireFrameworkEvent(new FrameworkEvent(FrameworkEvent.INFO, systemBundle, null));
        Assert.assertTrue(sentinel.await(10, TimeUnit.SECONDS));
        Assert.assertEquals(new ArrayList<FrameworkEvent>(), events);
    }

    @Test
    public void findFromInsideAFindHookDoesNotCallThatHookAgain() throws Exception {
        List<String> outerHookCalls = new ArrayList<>();
        List<String> lowerHookCalls = new ArrayList<>();
        registerHook(
                Integer.MAX_VALUE,
                (hookContext, name, filter, allServices, references) -> {
                    outerHookCalls.add(name);
                    try {
                        hookContext.getServiceReferences(FIND_HOOK, null);
                    } catch (InvalidSyntaxException e) {
                        throw new AssertionError(e);
                    }
                });
        registerHook(
                0,
                (hookContext, name, filter, allServices, references) -> lowerHookCalls.add(name));

        context.getServiceReferences(RUNNABLE, null);

        Assert.assertEquals(Arrays.asList(RUNNABLE), outerHookCalls);
        Assert.assertEquals(Arrays.asList(FIND_HOOK, RUNNABLE), lowerHookCalls);
    }

    @Test
    public void findHookRemovalOfHookReferencesDoesNotStopTheHookCalls() throws Exception {
        List<Integer> calls = new ArrayList<>();
        registerHook(
                Integer.MAX_VALUE,
                (hookContext, name, filter, allServices, references) -> {
                    calls.add(1);
                    if (FIND_HOOK.equals(name)) {
                        references.clear();
                    }
                });
        registerHook(0, recordingHook(calls, 2));

        ServiceReference[] hookReferences = context.getServiceReferences(FIND_HOOK, null);
        context.getServiceReferences(RUNNABLE, null);

        Assert.assertNull(hookReferences);
        Assert.assertEquals(Arrays.asList(1, 2, 1, 2), calls);
    }

    @Test
    public void findHookUnregisteredDuringTheFindIsNotCalled() throws Exception {
        List<Integer> calls = new ArrayList<>();
        ServiceRegistration[] second = new ServiceRegistration[1];
        registerHook(
                Integer.MAX_VALUE,
                (hookContext, name, filter, allServices, references) -> {
                    calls.add(1);
                    second[0].unregister();
                });
        second[0] = registerHook(0, recordingHook(calls, 2));

        context.getServiceReferences(RUNNABLE, null);

        Assert.assertEquals(Arrays.asList(1), calls);
    }

    @Test
    public void findHookUsedBeforeAndUnregisteredDuringTheFindIsNotCalled() throws Exception {
        List<Integer> calls = new ArrayList<>();
        boolean[] unregister = new boolean[1];
        ServiceRegistration[] second = new ServiceRegistration[1];
        registerHook(
                Integer.MAX_VALUE,
                (hookContext, name, filter, allServices, references) -> {
                    calls.add(1);
                    if (unregister[0]) {
                        second[0].unregister();
                    }
                });
        second[0] = registerHook(0, recordingHook(calls, 2));
        context.getServiceReferences(RUNNABLE, null);
        unregister[0] = true;

        context.getServiceReferences(RUNNABLE, null);

        Assert.assertEquals(Arrays.asList(1, 2, 1), calls);
    }

    @Test
    public void findHookFactoryIsGotOnceAndReleasedOnlyAtUnregister() throws Exception {
        List<String> factoryCalls = new ArrayList<>();
        FindHook hook = (hookContext, name, filter, allServices, references) -> {};
        ServiceFactory factory =
                new ServiceFactory() {
                    @Override
                    public Object getService(Bundle bundle, ServiceRegistration registration) {
                        factoryCalls.add("get");
                        return hook;
                    }

                    @Override
                    public void ungetService(
                            Bundle bundle, ServiceRegistration registration, Object service) {
                        factoryCalls.add("unget");
                    }
                };
        ServiceRegistration registration = context.registerService(FIND_HOOK, factory, null);

        context.getServiceReferences(RUNNABLE, null);
        context.getAllServiceReferences(RUNNABLE, null);
        context.getServiceReference(RUNNABLE);

        Assert.assertEquals(Arrays.asList("get"), factoryCalls);

        registration.unregister();

        Assert.assertEquals(Arrays.asList("get", "unget"), factoryCalls);
    }

    @Test
    public void findHookFactoryReleaseAtUnregisterSeesTheSystemBundleAsUser() throws Exception {
        List<Bundle[]> users = new ArrayList<>();
        FindHook hook = (hookContext, name, filter, allServices, references) -> {};
        ServiceFactory factory =
                new ServiceFactory() {
                    @Override
                    public Object getService(Bundle bundle, ServiceRegistration registration) {
                        return hook;
                    }

                    @Override
                    public void ungetService(
                            Bundle bundle, ServiceRegistration registration, Object service) {
                        ServiceReference reference = registration.getReference();
                        users.add(reference.getUsingBundles());
                    }
                };
        ServiceRegistration registration = context.registerService(FIND_HOOK, factory, null);
        context.getServiceReferences(RUNNABLE, null);

        registration.unregister();

        Assert.assertEquals(1, users.size());
        Assert.assertArrayEquals(new Bundle[] {context.getBundle()}, users.get(0));
        Assert.assertNull(registration.getReference().getUsingBundles());
    }

    @Test
    public void findHookFactoryReleaseIsNotCalledUnderTheRegistryLock() throws Exception {
        List<Boolean> locked = new ArrayList<>();
        FindHook hook = (hookContext, name, filter, allServices, references) -> {};
        ServiceFactory factory =
                new ServiceFactory() {
                    @Override
                    public Object getService(Bundle bundle, ServiceRegistration registration) {
                        return hook;
                    }

                    @Override
                    public void ungetService(
                            Bundle bundle, ServiceRegistration registration, Object service) {
                        ServiceRegistry registry = papoose.getServiceRegistry();
                        locked.add(registryLockIsHeld(registry));
                    }
                };
        ServiceRegistration registration = context.registerService(FIND_HOOK, factory, null);

        context.getServiceReferences(RUNNABLE, null);
        registration.unregister();

        Assert.assertEquals(Arrays.asList(false), locked);
    }

    @Test
    public void findHookFactoryIsGotAgainAfterItFails() throws Exception {
        List<Integer> calls = new ArrayList<>();
        FindHook hook = recordingHook(calls, 1);
        int[] gets = new int[1];
        ServiceFactory factory =
                new ServiceFactory() {
                    @Override
                    public Object getService(Bundle bundle, ServiceRegistration registration) {
                        gets[0]++;
                        if (gets[0] == 1) {
                            throw new IllegalStateException();
                        }
                        return hook;
                    }

                    @Override
                    public void ungetService(
                            Bundle bundle, ServiceRegistration registration, Object service) {}
                };
        context.registerService(FIND_HOOK, factory, null);

        context.getServiceReferences(RUNNABLE, null);
        context.getServiceReferences(RUNNABLE, null);

        Assert.assertEquals(Arrays.asList(1), calls);
    }

    private static boolean registryLockIsHeld(ServiceRegistry registry) {
        try {
            Field field = ServiceRegistry.class.getDeclaredField("lock");
            field.setAccessible(true);
            return Thread.holdsLock(field.get(registry));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private ServiceRegistration registerHook(int ranking, FindHook hook) {
        Hashtable<String, Object> properties = new Hashtable<>();
        properties.put(Constants.SERVICE_RANKING, ranking);

        return context.registerService(FIND_HOOK, hook, properties);
    }

    private static FindHook recordingHook(List<Integer> calls, int number) {
        return (hookContext, name, filter, allServices, references) -> calls.add(number);
    }
}
