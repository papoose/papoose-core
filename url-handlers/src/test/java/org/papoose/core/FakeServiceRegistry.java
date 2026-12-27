// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.Filter;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceReference;
import org.osgi.service.url.URLConstants;
import org.osgi.service.url.URLStreamHandlerService;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.ContentHandler;
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A service registry for tests. Its bundle context supports {@code addServiceListener}, {@code
 * createFilter}, {@code getService} and {@code ungetService}. The registry sends service events to
 * the listeners whose filter matches the service properties.
 *
 * <p>The registry removes a service before it sends the {@code UNREGISTERING} event. After that,
 * {@code getService} returns {@code null} and the reference returns no bundle.
 */
final class FakeServiceRegistry {
    private static final AtomicLong NEXT_ID = new AtomicLong(1);
    private final List<Registration> listeners = new CopyOnWriteArrayList<>();
    private final Map<ServiceReference, Object> services = new ConcurrentHashMap<>();
    private final Map<ServiceReference, Integer> useCounts = new ConcurrentHashMap<>();
    private final AtomicReference<Runnable> onGetService = new AtomicReference<>();
    private final Map<String, Runnable> onGetProperty = new ConcurrentHashMap<>();
    private final Bundle bundle =
            (Bundle)
                    Proxy.newProxyInstance(
                            Bundle.class.getClassLoader(),
                            new Class<?>[] {Bundle.class},
                            (proxy, method, args) -> invokeObjectMethod(proxy, method, args));
    private final BundleContext context =
            (BundleContext)
                    Proxy.newProxyInstance(
                            BundleContext.class.getClassLoader(),
                            new Class<?>[] {BundleContext.class},
                            (proxy, method, args) -> invokeContext(proxy, method, args));

    /**
     * Returns the bundle context of this registry.
     *
     * @return the bundle context
     */
    BundleContext context() {
        return context;
    }

    /**
     * Registers a URL stream handler service for one or more schemes.
     *
     * @param service the service
     * @param protocol the value of the {@code url.handler.protocol} property
     * @param ranking the service ranking
     * @return the reference of the service
     */
    ServiceReference registerUrlHandler(
            URLStreamHandlerService service, Object protocol, int ranking) {
        Hashtable<String, Object> properties = new Hashtable<>();
        properties.put(URLConstants.URL_HANDLER_PROTOCOL, protocol);
        properties.put(Constants.SERVICE_RANKING, ranking);

        return register(URLStreamHandlerService.class.getName(), service, properties);
    }

    /**
     * Registers a content handler service for one or more MIME types.
     *
     * @param handler the service
     * @param mimetype the value of the {@code url.content.mimetype} property
     * @param ranking the service ranking
     * @return the reference of the service
     */
    ServiceReference registerContentHandler(ContentHandler handler, Object mimetype, int ranking) {
        Hashtable<String, Object> properties = new Hashtable<>();
        properties.put(URLConstants.URL_CONTENT_MIMETYPE, mimetype);
        properties.put(Constants.SERVICE_RANKING, ranking);

        return register(ContentHandler.class.getName(), handler, properties);
    }

    /**
     * Registers a service and sends a {@code REGISTERED} event.
     *
     * @param className the class name of the service
     * @param service the service
     * @param properties the service properties
     * @return the reference of the service
     */
    ServiceReference register(String className, Object service, Dictionary<String, ?> properties) {
        Hashtable<String, Object> all = copy(properties);
        all.put(Constants.OBJECTCLASS, new String[] {className});
        all.put(Constants.SERVICE_ID, NEXT_ID.getAndIncrement());

        FakeReference reference = new FakeReference(all);
        services.put(reference, service);

        for (Registration registration : listeners) {
            if (registration.filter.match(all)) {
                registration.send(ServiceEvent.REGISTERED, reference);
            }
        }

        return reference;
    }

    /**
     * Replaces the properties of a service and sends a {@code MODIFIED} or {@code
     * MODIFIED_ENDMATCH} event. The service keeps its object class and service ID.
     *
     * @param reference the reference of the service
     * @param properties the new service properties
     */
    void setProperties(ServiceReference reference, Dictionary<String, ?> properties) {
        FakeReference fake = (FakeReference) reference;
        Hashtable<String, Object> before = fake.properties;
        Hashtable<String, Object> after = copy(properties);
        after.put(Constants.OBJECTCLASS, before.get(Constants.OBJECTCLASS));
        after.put(Constants.SERVICE_ID, before.get(Constants.SERVICE_ID));
        fake.properties = after;

        for (Registration registration : listeners) {
            if (registration.filter.match(after)) {
                registration.send(ServiceEvent.MODIFIED, reference);
            } else if (registration.filter.match(before)) {
                registration.send(ServiceEvent.MODIFIED_ENDMATCH, reference);
            }
        }
    }

    /**
     * Sets the service ranking of a service and sends the events of {@link #setProperties}.
     *
     * @param reference the reference of the service
     * @param ranking the new service ranking
     */
    void setRanking(ServiceReference reference, int ranking) {
        Hashtable<String, Object> properties = copy(((FakeReference) reference).properties);
        properties.put(Constants.SERVICE_RANKING, ranking);

        setProperties(reference, properties);
    }

    /**
     * Removes a service and then sends an {@code UNREGISTERING} event.
     *
     * @param reference the reference of the service
     */
    void unregister(ServiceReference reference) {
        if (services.remove(reference) == null) {
            return;
        }

        Hashtable<String, Object> properties = ((FakeReference) reference).properties;
        for (Registration registration : listeners) {
            if (registration.filter.match(properties)) {
                registration.send(ServiceEvent.UNREGISTERING, reference);
            }
        }
    }

    /**
     * Sets an action that the next {@code getService} call runs after it gets the service and
     * before it returns. The action runs one time.
     *
     * @param hook the action
     */
    void onNextGetService(Runnable hook) {
        onGetService.set(hook);
    }

    /**
     * Sets an action that the next {@code getProperty} call for a key runs after it reads the value
     * and before it returns. The action runs one time.
     *
     * @param key the property key
     * @param hook the action
     */
    void onNextGetProperty(String key, Runnable hook) {
        onGetProperty.put(key, hook);
    }

    /**
     * Returns the number of {@code getService} calls for a service that have no matching {@code
     * ungetService} call.
     *
     * @param reference the reference of the service
     * @return the use count of the service
     */
    int useCount(ServiceReference reference) {
        return useCounts.getOrDefault(reference, 0);
    }

    /** Unregisters each service that is still registered. */
    void unregisterAll() {
        List<ServiceReference> references = new ArrayList<>(services.keySet());
        for (ServiceReference reference : references) {
            unregister(reference);
        }
    }

    private Object invokeContext(Object proxy, Method method, Object[] args)
            throws InvalidSyntaxException {
        switch (method.getName()) {
            case "addServiceListener":
                String filter = args.length > 1 ? (String) args[1] : "(objectClass=*)";
                Filter compiled = FrameworkUtil.createFilter(filter);
                listeners.add(new Registration((ServiceListener) args[0], compiled));
                return null;
            case "createFilter":
                return FrameworkUtil.createFilter((String) args[0]);
            case "getService":
                return getService((ServiceReference) args[0]);
            case "ungetService":
                return ungetService((ServiceReference) args[0]);
            default:
                return invokeObjectMethod(proxy, method, args);
        }
    }

    private Object getService(ServiceReference reference) {
        Object service = services.get(reference);
        if (service == null) {
            return null;
        }

        useCounts.merge(reference, 1, Integer::sum);

        Runnable hook = onGetService.getAndSet(null);
        if (hook != null) {
            hook.run();
        }

        return service;
    }

    private boolean ungetService(ServiceReference reference) {
        Integer count = useCounts.get(reference);
        if (count == null || count == 0) {
            return false;
        }

        useCounts.put(reference, count - 1);
        return services.containsKey(reference);
    }

    private static Object invokeObjectMethod(Object proxy, Method method, Object[] args) {
        switch (method.getName()) {
            case "equals":
                return proxy == args[0];
            case "hashCode":
                return System.identityHashCode(proxy);
            case "toString":
                return "fake";
            default:
                throw new UnsupportedOperationException(method.getName());
        }
    }

    private static Hashtable<String, Object> copy(Dictionary<String, ?> properties) {
        Hashtable<String, Object> copy = new Hashtable<>();
        for (Enumeration<String> keys = properties.keys(); keys.hasMoreElements(); ) {
            String key = keys.nextElement();
            copy.put(key, properties.get(key));
        }
        return copy;
    }

    private static final class Registration {
        private final ServiceListener listener;
        private final Filter filter;

        Registration(ServiceListener listener, Filter filter) {
            this.listener = listener;
            this.filter = filter;
        }

        void send(int type, ServiceReference reference) {
            listener.serviceChanged(new ServiceEvent(type, reference));
        }
    }

    private final class FakeReference implements ServiceReference {
        private volatile Hashtable<String, Object> properties;

        FakeReference(Hashtable<String, Object> properties) {
            this.properties = properties;
        }

        public Object getProperty(String key) {
            Object value = properties.get(key);

            Runnable hook = onGetProperty.remove(key);
            if (hook != null) {
                hook.run();
            }

            return value;
        }

        public String[] getPropertyKeys() {
            return properties.keySet().toArray(new String[0]);
        }

        public Bundle getBundle() {
            return services.containsKey(this) ? bundle : null;
        }

        public Bundle[] getUsingBundles() {
            return null;
        }

        public boolean isAssignableTo(Bundle bundle, String className) {
            return true;
        }

        public int compareTo(Object reference) {
            Long id = (Long) properties.get(Constants.SERVICE_ID);
            Long other = (Long) ((FakeReference) reference).properties.get(Constants.SERVICE_ID);
            return other.compareTo(id);
        }
    }
}
