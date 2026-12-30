// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.BundleListener;
import org.osgi.framework.Filter;
import org.osgi.framework.FrameworkListener;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.papoose.core.spi.LocationMapper;
import org.papoose.core.util.Util;

import java.io.File;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.Dictionary;

/** */
class BundleContextProxy implements BundleContext {
    private final WeakReference<BundleController> reference;

    BundleContextProxy(BundleController bundle) {
        assert bundle != null;

        this.reference = new WeakReference<>(bundle);
    }

    public String getProperty(String key) {
        Object result = getFramework().getProperty(key);
        if (result instanceof String) {
            return (String) result;
        }
        return null;
    }

    public BundleController getBundle() {
        BundleController pinned = reference.get();
        if (pinned == null) {
            throw new IllegalStateException("This bundle is no longer valid");
        }
        return pinned;
    }

    public Bundle installBundle(String location) throws BundleException {
        return installBundle(location, null);
    }

    public Bundle installBundle(String location, InputStream inputStream) throws BundleException {
        if (inputStream == null) {
            try {
                LocationMapper mapper =
                        (LocationMapper)
                                getFramework().getProperty(LocationMapper.LOCATION_MANAGER);
                inputStream = mapper.mapLocationString(location);
            } catch (PapooseException e) {
                throw new BundleException("Unable to open a stream for location: " + location, e);
            }
        }

        return getFramework().getBundleManager().installBundle(location, inputStream);
    }

    public Bundle getBundle(long bundleId) {
        return getFramework().getBundleManager().getBundle(bundleId);
    }

    public Bundle[] getBundles() {
        return getFramework().getBundleManager().getBundles();
    }

    public void addServiceListener(ServiceListener serviceListener, String filterStr)
            throws InvalidSyntaxException {
        Filter filter =
                filterStr == null
                        ? DefaultFilter.TRUE
                        : new DefaultFilter(getFramework().getParser().parse(filterStr));
        getBundle().addServiceListener(this, serviceListener, filterStr, filter);
    }

    public void addServiceListener(ServiceListener serviceListener) {
        getBundle().addServiceListener(this, serviceListener, null, DefaultFilter.TRUE);
    }

    public void removeServiceListener(ServiceListener serviceListener) {
        getBundle().removeServiceListener(serviceListener);
    }

    public void addBundleListener(BundleListener bundleListener) {
        getBundle().addBundleListener(bundleListener);
    }

    public void removeBundleListener(BundleListener bundleListener) {
        getBundle().removeBundleListener(bundleListener);
    }

    public void addFrameworkListener(FrameworkListener frameworkListener) {
        getBundle().addFrameworkListener(frameworkListener);
    }

    public void removeFrameworkListener(FrameworkListener frameworkListener) {
        getBundle().removeFrameworkListener(frameworkListener);
    }

    @SuppressWarnings("rawtypes")
    public ServiceRegistration registerService(
            String[] clazzes, Object service, Dictionary properties) {
        return getBundle().registerService(clazzes, service, properties);
    }

    @SuppressWarnings("rawtypes")
    public ServiceRegistration registerService(
            String clazz, Object service, Dictionary properties) {
        return registerService(new String[] {clazz}, service, properties);
    }

    public ServiceReference[] getServiceReferences(String clazz, String filter)
            throws InvalidSyntaxException {
        return getBundle().getServiceReferences(this, clazz, filter);
    }

    public ServiceReference[] getAllServiceReferences(String clazz, String filter)
            throws InvalidSyntaxException {
        return getBundle().getAllServiceReferences(this, clazz, filter);
    }

    public ServiceReference getServiceReference(String clazz) {
        return getBundle().getServiceReference(this, clazz);
    }

    public Object getService(ServiceReference serviceReference) {
        return getBundle().getService(serviceReference);
    }

    public boolean ungetService(ServiceReference serviceReference) {
        return getBundle().ungetService(serviceReference);
    }

    public File getDataFile(String filename) {
        return new File(getBundle().getBundleStore().getDataRoot(), filename);
    }

    public Filter createFilter(String filter) throws InvalidSyntaxException {
        return new DefaultFilter(getFramework().getParser().parse(filter));
    }

    @Override
    public String toString() {
        BundleController pinned = reference.get();

        if (pinned == null) {
            return "";
        } else {
            return "["
                    + pinned.getBundleId()
                    + "]:"
                    + Util.bundleStateToString(pinned.getState())
                    + "  "
                    + pinned.getSymbolicName()
                    + " - "
                    + pinned.getVersion();
        }
    }

    private Papoose getFramework() {
        return getBundle().getFramework();
    }
}
