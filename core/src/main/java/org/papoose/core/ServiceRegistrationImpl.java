// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Bundle;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.Hashtable;
import java.util.List;

/**
 * The framework implementation of {@link ServiceRegistration}. It holds the service properties, the
 * service ID, and a weak reference to the service registry.
 */
public final class ServiceRegistrationImpl implements ServiceRegistration {
    private final Dictionary<String, Object> properties;
    private final long serviceId;
    private final WeakReference<ServiceRegistry> serviceRegistry;

    /**
     * Creates a service registration. The constructor reads the service ID from the {@code
     * service.id} property.
     *
     * @param properties the service properties. They must contain a {@code Long} service ID and an
     *     {@code Integer} service ranking.
     * @param serviceRegistry the service registry for this registration
     */
    public ServiceRegistrationImpl(
            Dictionary<String, Object> properties, ServiceRegistry serviceRegistry) {
        assert properties != null;
        assert properties.get(Constants.SERVICE_RANKING) instanceof Integer;
        assert serviceRegistry != null;

        this.properties = properties;
        this.serviceId = (Long) properties.get(Constants.SERVICE_ID);
        this.serviceRegistry = new WeakReference<>(serviceRegistry);
    }

    long getServiceId() {
        return serviceId;
    }

    /** {@inheritDoc} */
    public ServiceReference getReference() {
        return new ServiceReferenceImpl();
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public void setProperties(Dictionary properties) {
        ServiceRegistry pinnedRegistry = serviceRegistry.get();
        if (pinnedRegistry == null) {
            throw new IllegalStateException("Papoose framework already removed");
        }

        pinnedRegistry.lock(serviceId);

        try {
            pinnedRegistry.validate(serviceId);

            ServiceRegistry.rejectCaseVariants(properties);

            Dictionary<String, Object> old = new Hashtable<>();

            Enumeration<String> enumeration = this.properties.keys();
            while (enumeration.hasMoreElements()) {
                String key = enumeration.nextElement();
                old.put(key, this.properties.get(key));
            }

            enumeration = this.properties.keys();
            while (enumeration.hasMoreElements()) {
                String key = enumeration.nextElement();
                if (!Constants.OBJECTCLASS.equals(key) && !Constants.SERVICE_ID.equals(key)) {
                    this.properties.remove(key);
                }
            }

            //noinspection unchecked
            enumeration = properties.keys();
            while (enumeration.hasMoreElements()) {
                String key = enumeration.nextElement();
                if (!ServiceRegistry.isReservedKey(key)) {
                    this.properties.put(key, properties.get(key));
                }
            }
            if (this.properties.get(Constants.SERVICE_RANKING) == null) {
                this.properties.put(Constants.SERVICE_RANKING, 0);
            }

            pinnedRegistry.setProperties(serviceId, old);
        } finally {
            pinnedRegistry.unlock(serviceId);
        }
    }

    /** {@inheritDoc} */
    public void unregister() {
        ServiceRegistry pinnedRegistry = serviceRegistry.get();
        if (pinnedRegistry == null) {
            throw new IllegalStateException("Papoose framework already removed");
        }

        pinnedRegistry.unregister(serviceId);
    }

    @Override
    public String toString() {
        return Arrays.toString((Object[]) properties.get(Constants.OBJECTCLASS)) + "/" + serviceId;
    }

    /** The {@link ServiceReference} of the service of this registration. */
    public final class ServiceReferenceImpl implements ServiceReference {
        /** {@inheritDoc} */
        public Object getProperty(String key) {
            return properties.get(key);
        }

        /** {@inheritDoc} */
        public String[] getPropertyKeys() {
            List<String> keys = new ArrayList<>();
            Enumeration<String> enumeration = properties.keys();

            while (enumeration.hasMoreElements()) {
                keys.add(enumeration.nextElement());
            }

            return keys.toArray(new String[keys.size()]);
        }

        /** {@inheritDoc} */
        public Bundle getBundle() {
            ServiceRegistry pinnedRegistry = serviceRegistry.get();
            if (pinnedRegistry == null) {
                throw new IllegalStateException("Papoose framework already removed");
            }

            return pinnedRegistry.getBundle(serviceId);
        }

        /** {@inheritDoc} */
        public Bundle[] getUsingBundles() {
            ServiceRegistry pinnedRegistry = serviceRegistry.get();
            if (pinnedRegistry == null) {
                throw new IllegalStateException("Papoose framework already removed");
            }

            return pinnedRegistry.getUsingBundles(serviceId);
        }

        /** {@inheritDoc} */
        public boolean isAssignableTo(Bundle bundle, String className) {
            ServiceRegistry pinnedRegistry = serviceRegistry.get();
            if (pinnedRegistry == null) {
                throw new IllegalStateException("Papoose framework already removed");
            }

            return pinnedRegistry.isAssignableTo(serviceId, bundle, className);
        }

        Dictionary<String, Object> getProperties() {
            return properties;
        }

        long getServiceId() {
            return serviceId;
        }

        private WeakReference<ServiceRegistry> getServiceRegistry() {
            return serviceRegistry;
        }

        @Override
        public int compareTo(Object o) {
            ServiceReferenceImpl their = (ServiceReferenceImpl) o;

            if (serviceId == their.getServiceId()) {
                return 0;
            }

            Integer myRank = (Integer) getProperty(Constants.SERVICE_RANKING);
            Integer theirRank = (Integer) their.getProperty(Constants.SERVICE_RANKING);
            int result = myRank.compareTo(theirRank);

            if (result != 0) {
                return result;
            }

            return Long.compare(their.getServiceId(), serviceId);
        }

        @SuppressWarnings({"RedundantIfStatement"})
        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof ServiceReferenceImpl)) {
                return false;
            }

            ServiceReferenceImpl that = (ServiceReferenceImpl) o;

            if (serviceId != that.getServiceId()) {
                return false;
            }

            ServiceRegistry myRegistry = serviceRegistry.get();
            ServiceRegistry theirRegistry = that.getServiceRegistry().get();

            if (myRegistry != theirRegistry) {
                return false;
            }

            return true;
        }

        @Override
        public int hashCode() {
            ServiceRegistry registry = serviceRegistry.get();
            int result = registry != null ? registry.hashCode() : 0;
            result = 31 * result + Long.valueOf(serviceId).hashCode();
            return result;
        }

        @Override
        public String toString() {
            return Arrays.toString((Object[]) properties.get(Constants.OBJECTCLASS))
                    + "/"
                    + serviceId;
        }
    }
}
