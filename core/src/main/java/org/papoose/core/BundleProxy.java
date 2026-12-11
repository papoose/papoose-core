// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.Version;

import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.Map;

/**
 * A {@link Bundle} that delegates each call to a bundle that it holds by a weak reference. Each
 * call throws {@link IllegalStateException} after the garbage collector clears the reference.
 */
public class BundleProxy implements Bundle {
    private final WeakReference<Bundle> reference;

    /**
     * Creates a proxy for the given bundle.
     *
     * @param bundle the bundle that the proxy delegates to
     */
    public BundleProxy(Bundle bundle) {
        assert bundle != null;

        reference = new WeakReference<>(bundle);
    }

    private Bundle getBundle() {
        Bundle pinnedBundle = reference.get();
        if (pinnedBundle == null) {
            throw new IllegalStateException("Bundle has been removed");
        }
        return pinnedBundle;
    }

    public int getState() {
        return getBundle().getState();
    }

    @Override
    public void start(int options) throws BundleException {
        getBundle().start(options);
    }

    @Override
    public void start() throws BundleException {
        getBundle().start();
    }

    @Override
    public void stop(int options) throws BundleException {
        getBundle().stop(options);
    }

    @Override
    public void stop() throws BundleException {
        getBundle().stop();
    }

    @Override
    public void update(InputStream input) throws BundleException {
        getBundle().update(input);
    }

    @Override
    public void update() throws BundleException {
        getBundle().update();
    }

    @Override
    public void uninstall() throws BundleException {
        getBundle().uninstall();
    }

    @SuppressWarnings("rawtypes")
    public Dictionary getHeaders() {
        return getBundle().getHeaders();
    }

    public long getBundleId() {
        return getBundle().getBundleId();
    }

    public String getLocation() {
        return getBundle().getLocation();
    }

    public ServiceReference[] getRegisteredServices() {
        return getBundle().getRegisteredServices();
    }

    public ServiceReference[] getServicesInUse() {
        return getBundle().getServicesInUse();
    }

    @Override
    public boolean hasPermission(Object permission) {
        return getBundle().hasPermission(permission);
    }

    @Override
    public URL getResource(String name) {
        return getBundle().getResource(name);
    }

    @Override
    @SuppressWarnings("rawtypes")
    public Dictionary getHeaders(String locale) {
        return getBundle().getHeaders(locale);
    }

    public String getSymbolicName() {
        return getBundle().getSymbolicName();
    }

    @Override
    public Class<?> loadClass(String name) throws ClassNotFoundException {
        return getBundle().loadClass(name);
    }

    @Override
    @SuppressWarnings("rawtypes")
    public Enumeration getResources(String name) throws IOException {
        return getBundle().getResources(name);
    }

    @Override
    @SuppressWarnings("rawtypes")
    public Enumeration getEntryPaths(String path) {
        return getBundle().getEntryPaths(path);
    }

    @Override
    public URL getEntry(String path) {
        return getBundle().getEntry(path);
    }

    public long getLastModified() {
        return getBundle().getLastModified();
    }

    @Override
    @SuppressWarnings("rawtypes")
    public Enumeration findEntries(String path, String filePattern, boolean recurse) {
        return getBundle().findEntries(path, filePattern, recurse);
    }

    public BundleContext getBundleContext() {
        return getBundle().getBundleContext();
    }

    @Override
    @SuppressWarnings("rawtypes")
    public Map getSignerCertificates(int signersType) {
        return getBundle().getSignerCertificates(signersType);
    }

    public Version getVersion() {
        return getBundle().getVersion();
    }
}
