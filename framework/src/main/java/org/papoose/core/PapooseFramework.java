// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.FrameworkListener;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.Version;
import org.osgi.framework.launch.Framework;
import org.papoose.core.util.Util;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

/** */
class PapooseFramework implements Framework {
    private static final String CLASS_NAME = PapooseFramework.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final Object lock = new Object();
    private final Papoose framework;
    private final AtomicReference<SystemBundleController> systemBundle = new AtomicReference<>();
    private volatile NonDaemonThread nonDaemon;

    PapooseFramework(Papoose framework) {
        assert framework != null;

        this.framework = framework;

        if (LOGGER.isLoggable(Level.CONFIG)) {
            LOGGER.config("framework: " + framework);
        }
    }

    /** {@inheritDoc} */
    public void init() throws BundleException {
        SecurityManager sm = System.getSecurityManager();
        if (sm != null) {
            sm.checkPermission(new AdminPermission(this, AdminPermission.EXECUTE));
        }

        synchronized (lock) {
            try {
                framework.init();

                systemBundle.set(
                        (SystemBundleController) framework.getSystemBundleContext().getBundle());
            } catch (PapooseException pe) {
                BundleException be = new BundleException("Unable to start framework", pe);
                LOGGER.throwing(CLASS_NAME, "init", be);
                throw be;
            }
        }
    }

    /** {@inheritDoc} */
    public FrameworkEvent waitForStop(long timeout) throws InterruptedException {
        if (systemBundle.get() == null) {
            return new FrameworkEvent(FrameworkEvent.STOPPED, this, null);
        } // todo: ???

        FrameworkEvent frameworkEvent = framework.waitForStop(timeout);

        return frameworkEvent;
    }

    /** {@inheritDoc} */
    public void start() throws BundleException {
        SecurityManager sm = System.getSecurityManager();
        if (sm != null) {
            sm.checkPermission(new AdminPermission(this, AdminPermission.EXECUTE));
        }

        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        nonDaemon = new NonDaemonThread();
        Thread t = new Thread(nonDaemon, "Daemon thread for " + framework.getFrameworkName());
        t.setDaemon(false);
        t.start();

        systemBundle
                .get()
                .addFrameworkListener(
                        new FrameworkListener() {
                            public void frameworkEvent(FrameworkEvent event) {
                                if (event.getType() >= FrameworkEvent.STOPPED) {
                                    nonDaemon.stop();
                                    nonDaemon = null;
                                }
                            }
                        });

        systemBundle.get().start();
    }

    /** {@inheritDoc} */
    public int getState() {
        int result = systemBundle.get() == null ? INSTALLED : systemBundle.get().getState();

        return result;
    }

    /** {@inheritDoc} */
    public void start(int options) throws BundleException {
        start();
    }

    /** {@inheritDoc} */
    public void stop() throws BundleException {
        SecurityManager sm = System.getSecurityManager();
        if (sm != null) {
            sm.checkPermission(new AdminPermission(this, AdminPermission.EXECUTE));
        }

        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        systemBundle.get().stop();
    }

    /** {@inheritDoc} */
    public void stop(int options) throws BundleException {
        stop();
    }

    /** {@inheritDoc} */
    public void uninstall() throws BundleException {
        SecurityManager sm = System.getSecurityManager();
        if (sm != null) {
            sm.checkPermission(new AdminPermission(this, AdminPermission.LIFECYCLE));
        }

        throw new BundleException("Should not have called uninstall on framework instance");
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Dictionary getHeaders() {
        SecurityManager sm = System.getSecurityManager();
        if (sm != null) {
            sm.checkPermission(new AdminPermission(this, AdminPermission.METADATA));
        }

        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        Dictionary result = systemBundle.get().getHeaders();

        return result;
    }

    /** {@inheritDoc} */
    public void update() throws BundleException {
        SecurityManager sm = System.getSecurityManager();
        if (sm != null) {
            sm.checkPermission(new AdminPermission(this, AdminPermission.LIFECYCLE));
        }

        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        systemBundle.get().update();
    }

    /** {@inheritDoc} */
    public void update(InputStream in) throws BundleException {
        Util.close(in);

        update();
    }

    /** {@inheritDoc} */
    public long getBundleId() {
        return 0;
    }

    /** {@inheritDoc} */
    public String getLocation() {
        SecurityManager sm = System.getSecurityManager();
        if (sm != null) {
            sm.checkPermission(new AdminPermission(this, AdminPermission.METADATA));
        }

        return Constants.SYSTEM_BUNDLE_LOCATION;
    }

    /** {@inheritDoc} */
    public ServiceReference[] getRegisteredServices() {
        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        ServiceReference[] result = systemBundle.get().getRegisteredServices();

        return result;
    }

    /** {@inheritDoc} */
    public ServiceReference[] getServicesInUse() {
        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        ServiceReference[] result = systemBundle.get().getServicesInUse();

        return result;
    }

    /** {@inheritDoc} */
    public boolean hasPermission(Object permission) {
        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        boolean result = systemBundle.get().hasPermission(permission);

        return result;
    }

    /** {@inheritDoc} */
    public URL getResource(String name) {
        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        URL result = systemBundle.get().getResource(name);

        return result;
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Dictionary getHeaders(String locale) {
        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        Dictionary result = systemBundle.get().getHeaders(locale);

        return result;
    }

    /** {@inheritDoc} */
    public String getSymbolicName() {
        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        String result = systemBundle.get().getSymbolicName();

        return result;
    }

    /** {@inheritDoc} */
    public Class<?> loadClass(String name) throws ClassNotFoundException {
        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        Class<?> result = systemBundle.get().loadClass(name);

        return result;
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Enumeration getResources(String name) throws IOException {
        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        Enumeration result = systemBundle.get().getResources(name);

        return result;
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Enumeration getEntryPaths(String path) {
        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        Enumeration result = systemBundle.get().getEntryPaths(path);

        return result;
    }

    /** {@inheritDoc} */
    public URL getEntry(String path) {
        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        URL result = systemBundle.get().getEntry(path);

        return result;
    }

    /** {@inheritDoc} */
    public long getLastModified() {
        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        long result = systemBundle.get().getLastModified();

        return result;
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Enumeration findEntries(String path, String filePattern, boolean recurse) {
        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        Enumeration result = systemBundle.get().findEntries(path, filePattern, recurse);

        return result;
    }

    /** {@inheritDoc} */
    public BundleContext getBundleContext() {
        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        BundleContext result = systemBundle.get().getBundleContext();

        return result;
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Map getSignerCertificates(int signersType) {
        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        Map result = systemBundle.get().getSignerCertificates(signersType);

        return result;
    }

    /** {@inheritDoc} */
    public Version getVersion() {
        if (systemBundle.get() == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        Version result = systemBundle.get().getVersion();

        return result;
    }

    @Override
    public String toString() {
        return framework.toString();
    }
}
