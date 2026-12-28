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
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.papoose.core.mock.MockStore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/** Tests the checks that {@link ServiceRegistry} makes when a bundle registers a service. */
public class ServiceRegistryRegisterTest {
    private static final String RUNNABLE = Runnable.class.getName();
    private static final String BASE = Base.class.getName();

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
    public void registerServiceAcceptsSuperclassName() {
        ServiceRegistration registration = context.registerService(BASE, new Sub(), null);

        Assert.assertNotNull(registration);
        Assert.assertNotNull(context.getServiceReference(BASE));
    }

    @Test
    public void registerServiceAcceptsServiceFactoryUnderAnyName() {
        ServiceRegistration registration =
                context.registerService(RUNNABLE, new SubFactory(), null);

        Assert.assertNotNull(registration);
    }

    @Test
    public void registerServiceAcceptsDuplicateClassNames() {
        String[] names = {RUNNABLE, Object.class.getName(), Object.class.getName()};

        ServiceRegistration registration = context.registerService(names, new Task(), null);

        Assert.assertNotNull(registration);
    }

    @Test
    public void registerServiceRejectsObjectThatIsNotAnInstance() {
        try {
            context.registerService(RUNNABLE, new Sub(), null);
            Assert.fail("IllegalArgumentException expected");
        } catch (IllegalArgumentException expected) {
            // The service object is not a Runnable.
        }

        Assert.assertNull(context.getServiceReference(RUNNABLE));
    }

    @Test
    public void systemBundleRegisterServiceRejectsClassThatFrameworkCannotLoad() throws Exception {
        Thread thread = Thread.currentThread();
        ClassLoader contextClassLoader = thread.getContextClassLoader();
        Papoose isolated;
        thread.setContextClassLoader(new ClassLoader(null) {});
        try {
            isolated =
                    new Papoose(
                            new MockStore(), new ScheduledThreadPoolExecutor(1), new Properties());
        } finally {
            thread.setContextClassLoader(contextClassLoader);
        }
        isolated.start();

        try {
            BundleContext isolatedContext = isolated.getSystemBundleContext();
            String task = Task.class.getName();

            try {
                isolatedContext.registerService(task, new Task(), null);
                Assert.fail("IllegalArgumentException expected");
            } catch (IllegalArgumentException expected) {
                // The parent class loader of the framework cannot load the class.
            }

            Assert.assertNull(isolatedContext.getServiceReference(task));
        } finally {
            isolated.stop();
            isolated.waitForStop(0);
        }
    }

    @Test
    public void getServiceReferencesReturnsOnlyServicesOfTheClass() throws Exception {
        ServiceRegistration task = context.registerService(RUNNABLE, new Task(), null);
        context.registerService(BASE, new Sub(), null);

        ServiceReference[] references = context.getServiceReferences(RUNNABLE, null);
        ServiceReference[] allReferences = context.getAllServiceReferences(RUNNABLE, null);

        Assert.assertEquals(1, references.length);
        Assert.assertEquals(task.getReference(), references[0]);
        Assert.assertEquals(1, allReferences.length);
        Assert.assertEquals(task.getReference(), allReferences[0]);
    }

    @Test
    public void getAllServiceReferencesMatchesAttributeWithoutCase() throws Exception {
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put("name", "x");
        ServiceRegistration task = context.registerService(RUNNABLE, new Task(), properties);

        ServiceReference[] references = context.getAllServiceReferences(RUNNABLE, "(NAME=x)");

        Assert.assertNotNull(references);
        Assert.assertEquals(1, references.length);
        Assert.assertEquals(task.getReference(), references[0]);
    }

    @Test
    public void getServiceReferencesOmitsUnregisteredServiceWithDuplicateClassNames()
            throws Exception {
        String[] names = {RUNNABLE, RUNNABLE};
        ServiceRegistration registration = context.registerService(names, new Task(), null);

        registration.unregister();

        Assert.assertNull(context.getServiceReferences(RUNNABLE, null));
        Assert.assertNull(context.getAllServiceReferences(RUNNABLE, null));
    }

    @Test
    public void getServiceReferencesWithoutClassReturnsServicesOfAllClasses() throws Exception {
        context.registerService(RUNNABLE, new Task(), null);
        context.registerService(BASE, new Sub(), null);
        String filter = "(|(objectClass=" + RUNNABLE + ")(objectClass=" + BASE + "))";

        ServiceReference[] references = context.getServiceReferences(null, filter);

        Assert.assertEquals(2, references.length);
    }

    @Test
    public void registerServiceOverridesCaseVariantOfObjectClass() {
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put("OBJECTCLASS", "bundle value");

        ServiceRegistration registration =
                context.registerService(RUNNABLE, new Task(), properties);

        ServiceReference reference = registration.getReference();
        List<String> keys = keysEqualIgnoringCase(reference, Constants.OBJECTCLASS);
        Assert.assertEquals(1, keys.size());
        Assert.assertEquals(Constants.OBJECTCLASS, keys.get(0));
        Object objectClass = reference.getProperty(Constants.OBJECTCLASS);
        Assert.assertArrayEquals(new String[] {RUNNABLE}, (String[]) objectClass);
    }

    @Test
    public void setPropertiesIgnoresCaseVariantOfObjectClass() {
        ServiceRegistration registration = context.registerService(RUNNABLE, new Task(), null);
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put("ObjectClass", "bundle value");

        registration.setProperties(properties);

        ServiceReference reference = registration.getReference();
        List<String> keys = keysEqualIgnoringCase(reference, Constants.OBJECTCLASS);
        Assert.assertEquals(1, keys.size());
        Assert.assertEquals(Constants.OBJECTCLASS, keys.get(0));
        Object objectClass = reference.getProperty(Constants.OBJECTCLASS);
        Assert.assertArrayEquals(new String[] {RUNNABLE}, (String[]) objectClass);
    }

    @Test
    public void registerServiceIgnoresCaseVariantOfServiceId() {
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put("SERVICE.ID", 99L);

        ServiceRegistration registration =
                context.registerService(RUNNABLE, new Task(), properties);

        ServiceReference reference = registration.getReference();
        List<String> keys = keysEqualIgnoringCase(reference, Constants.SERVICE_ID);
        Assert.assertEquals(1, keys.size());
        Assert.assertEquals(Constants.SERVICE_ID, keys.get(0));
        Object serviceId = reference.getProperty(Constants.SERVICE_ID);
        Assert.assertNotEquals(99L, serviceId);
    }

    @Test
    public void registerServiceRejectsKeysThatDifferOnlyInCase() {
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put("key", 1);
        properties.put("KEY", 2);

        try {
            context.registerService(RUNNABLE, new Task(), properties);
            Assert.fail("IllegalArgumentException expected");
        } catch (IllegalArgumentException expected) {
            // The keys differ only in case.
        }

        Assert.assertNull(context.getServiceReference(RUNNABLE));
    }

    @Test
    public void setPropertiesRejectsKeysThatDifferOnlyInCase() {
        Dictionary<String, Object> initial = new Hashtable<>();
        initial.put("a", 1);
        ServiceRegistration registration = context.registerService(RUNNABLE, new Task(), initial);
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put("key", 1);
        properties.put("KEY", 2);

        try {
            registration.setProperties(properties);
            Assert.fail("IllegalArgumentException expected");
        } catch (IllegalArgumentException expected) {
            // The keys differ only in case.
        }

        ServiceReference reference = registration.getReference();
        Assert.assertEquals(1, reference.getProperty("a"));
        Assert.assertNull(reference.getProperty("key"));
        Assert.assertNull(reference.getProperty("KEY"));
    }

    @Test
    public void setPropertiesKeepsOldPropertiesReadableDuringTheUpdate() {
        Dictionary<String, Object> initial = new Hashtable<>();
        initial.put("a", 1);
        initial.put(Constants.SERVICE_RANKING, 5);
        ServiceRegistration registration = context.registerService(RUNNABLE, new Task(), initial);
        ServiceReference reference = registration.getReference();
        List<Object> seen = new ArrayList<>();
        Dictionary<String, Object> properties =
                new Hashtable<String, Object>() {
                    @Override
                    public synchronized Object get(Object key) {
                        seen.add(reference.getProperty("a"));
                        seen.add(reference.getProperty(Constants.SERVICE_RANKING));
                        return super.get(key);
                    }
                };
        properties.put("a", 2);

        registration.setProperties(properties);

        Assert.assertEquals(Arrays.asList(1, 5), seen);
        Assert.assertEquals(2, reference.getProperty("a"));
        Assert.assertEquals(0, reference.getProperty(Constants.SERVICE_RANKING));
    }

    @Test
    public void registerServiceReplacesRankingThatIsNotAnIntegerWithZero() throws Exception {
        ServiceRegistration first = context.registerService(RUNNABLE, new Task(), null);
        Object[] rankings = {"5", 5L, "high"};

        for (Object ranking : rankings) {
            Dictionary<String, Object> properties = new Hashtable<>();
            properties.put(Constants.SERVICE_RANKING, ranking);

            ServiceRegistration second = context.registerService(RUNNABLE, new Task(), properties);

            ServiceReference[] references = context.getServiceReferences(RUNNABLE, null);
            Assert.assertArrayEquals(
                    new Object[] {first.getReference(), second.getReference()}, references);
            Assert.assertEquals(first.getReference(), context.getServiceReference(RUNNABLE));
            Assert.assertEquals(0, second.getReference().getProperty(Constants.SERVICE_RANKING));

            second.unregister();
        }
    }

    @Test
    public void setPropertiesReplacesRankingThatIsNotAnIntegerWithZero() throws Exception {
        ServiceRegistration first = context.registerService(RUNNABLE, new Task(), null);
        ServiceRegistration second = context.registerService(RUNNABLE, new Task(), null);
        Object[] rankings = {"5", 5L, "high"};

        for (Object ranking : rankings) {
            Dictionary<String, Object> properties = new Hashtable<>();
            properties.put(Constants.SERVICE_RANKING, ranking);

            second.setProperties(properties);

            ServiceReference[] references = context.getServiceReferences(RUNNABLE, null);
            Assert.assertArrayEquals(
                    new Object[] {first.getReference(), second.getReference()}, references);
            Assert.assertEquals(first.getReference(), context.getServiceReference(RUNNABLE));
            Assert.assertTrue(first.getReference().compareTo(second.getReference()) > 0);
            Assert.assertEquals(0, second.getReference().getProperty(Constants.SERVICE_RANKING));
        }
    }

    @Test
    public void getPropertyIgnoresCaseOfKeyAfterRegisterService() {
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put("Some.Key", "x");

        ServiceRegistration registration =
                context.registerService(RUNNABLE, new Task(), properties);

        ServiceReference reference = registration.getReference();
        Assert.assertEquals("x", reference.getProperty("Some.Key"));
        Assert.assertEquals("x", reference.getProperty("some.key"));
        Assert.assertEquals("x", reference.getProperty("SOME.KEY"));
        Assert.assertNotNull(reference.getProperty("OBJECTCLASS"));
        Assert.assertNull(reference.getProperty("other"));
        Assert.assertEquals(
                Arrays.asList("Some.Key"), keysEqualIgnoringCase(reference, "some.key"));
    }

    @Test
    public void getPropertyIgnoresCaseOfKeyAfterSetProperties() {
        ServiceRegistration registration = context.registerService(RUNNABLE, new Task(), null);
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put("Some.Key", "x");

        registration.setProperties(properties);

        ServiceReference reference = registration.getReference();
        Assert.assertEquals("x", reference.getProperty("some.key"));
        Assert.assertEquals("x", reference.getProperty("SOME.KEY"));
        Assert.assertEquals(
                Arrays.asList("Some.Key"), keysEqualIgnoringCase(reference, "some.key"));
    }

    @Test
    public void registerServiceUsesRankingUnderCaseVariantOfKey() {
        context.registerService(RUNNABLE, new Task(), null);
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put("Service.Ranking", 5);

        ServiceRegistration registration =
                context.registerService(RUNNABLE, new Task(), properties);

        ServiceReference reference = registration.getReference();
        Assert.assertEquals(reference, context.getServiceReference(RUNNABLE));
        Assert.assertEquals(5, reference.getProperty(Constants.SERVICE_RANKING));
        Assert.assertEquals(
                Arrays.asList("Service.Ranking"),
                keysEqualIgnoringCase(reference, Constants.SERVICE_RANKING));
    }

    @Test
    public void setPropertiesUsesRankingUnderCaseVariantOfKey() {
        context.registerService(RUNNABLE, new Task(), null);
        ServiceRegistration registration = context.registerService(RUNNABLE, new Task(), null);
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put("Service.Ranking", 5);

        registration.setProperties(properties);

        ServiceReference reference = registration.getReference();
        Assert.assertEquals(reference, context.getServiceReference(RUNNABLE));
        Assert.assertEquals(5, reference.getProperty(Constants.SERVICE_RANKING));
        Assert.assertEquals(
                Arrays.asList("Service.Ranking"),
                keysEqualIgnoringCase(reference, Constants.SERVICE_RANKING));
    }

    @Test
    public void registerServiceRejectsKeysThatDifferOnlyInDottedCase() {
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put("i", 1);
        properties.put("\u0130", 2);

        try {
            context.registerService(RUNNABLE, new Task(), properties);
            Assert.fail("IllegalArgumentException expected");
        } catch (IllegalArgumentException expected) {
            // String.equalsIgnoreCase finds that the keys are equal.
        }
    }

    @Test
    public void getServiceAcceptsFactoryObjectUnderSuperclassName() {
        SubFactory factory = new SubFactory();
        ServiceRegistration registration = context.registerService(BASE, factory, null);
        ServiceReference reference = registration.getReference();

        Object service = context.getService(reference);

        Assert.assertSame(factory.service, service);
    }

    @Test
    public void getServiceReturnsNullForFactoryObjectThatIsNotAnInstance() {
        ServiceRegistration registration =
                context.registerService(RUNNABLE, new SubFactory(), null);
        ServiceReference reference = registration.getReference();

        Object service = context.getService(reference);

        Assert.assertNull(service);
    }

    private static List<String> keysEqualIgnoringCase(ServiceReference reference, String key) {
        List<String> keys = new ArrayList<>();
        for (String candidate : reference.getPropertyKeys()) {
            if (key.equalsIgnoreCase(candidate)) {
                keys.add(candidate);
            }
        }

        return keys;
    }

    /** A superclass of a service object. */
    public static class Base {}

    /** A service object whose superclass is {@link Base}. */
    public static class Sub extends Base {}

    /** A service object that is a {@link Runnable}. */
    public static class Task implements Runnable {
        @Override
        public void run() {}
    }

    /** A service factory that returns one {@link Sub} object and is not a {@link Runnable}. */
    public static class SubFactory implements ServiceFactory {
        private final Sub service = new Sub();

        @Override
        public Object getService(Bundle bundle, ServiceRegistration registration) {
            return service;
        }

        @Override
        public void ungetService(Bundle bundle, ServiceRegistration registration, Object service) {}
    }
}
