// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.Version;
import org.osgi.framework.launch.Framework;
import org.papoose.core.util.Util;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.security.AllPermission;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/** */
class PapooseFramework implements Framework {
    private static final String CLASS_NAME = PapooseFramework.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final Object lock = new Object();
    private final Papoose framework;
    private Thread nonDaemon;

    PapooseFramework(Papoose framework) {
        assert framework != null;

        this.framework = framework;

        if (LOGGER.isLoggable(Level.CONFIG)) {
            LOGGER.config("framework: " + framework);
        }
    }

    /**
     * Initializes the framework, as {@link Papoose#init()} says.
     *
     * @throws BundleException if the initialization fails
     * @throws SecurityException if the caller does not have {@link AdminPermission#EXECUTE} for the
     *     framework or {@link AllPermission}, or if the {@code org.osgi.framework.security}
     *     property is set and a security manager is installed
     */
    public void init() throws BundleException {
        checkExecute();

        synchronized (lock) {
            try {
                framework.init();
            } catch (PapooseException pe) {
                BundleException be = new BundleException("Unable to start framework", pe);
                LOGGER.throwing(CLASS_NAME, "init", be);
                throw be;
            }
        }
    }

    /**
     * Waits until the framework stops. Before the first initialization, this method returns a
     * {@code STOPPED} event at once.
     *
     * @param timeout the maximum time to wait in milliseconds, or 0 to wait with no limit
     * @return the stop event, or a {@code WAIT_TIMEDOUT} event
     * @throws InterruptedException if an interrupt stops the wait
     */
    public FrameworkEvent waitForStop(long timeout) throws InterruptedException {
        if (framework.getLastSystemBundle() == null) {
            if (timeout < 0) {
                throw new IllegalArgumentException("Timeout cannot be negative");
            }

            return new FrameworkEvent(FrameworkEvent.STOPPED, this, null);
        }

        FrameworkEvent frameworkEvent = framework.waitForStop(timeout);

        return frameworkEvent;
    }

    /**
     * Starts the framework, as {@link Papoose#start()} says. The framework initializes first if it
     * is in the {@code INSTALLED} or {@code RESOLVED} state. Until the framework stops, a thread
     * that is not a daemon thread keeps the VM running.
     *
     * @throws BundleException if the framework fails to start
     * @throws SecurityException if the caller does not have {@link AdminPermission#EXECUTE} for the
     *     framework or {@link AllPermission}, or if the {@code org.osgi.framework.security}
     *     property is set and a security manager is installed
     */
    public void start() throws BundleException {
        checkExecute();

        synchronized (lock) {
            try {
                framework.start();
            } catch (PapooseException pe) {
                BundleException be = new BundleException("Unable to start framework", pe);
                LOGGER.throwing(CLASS_NAME, "start", be);
                throw be;
            }

            if (nonDaemon == null || !nonDaemon.isAlive()) {
                nonDaemon =
                        new Thread(
                                new NonDaemonThread(framework),
                                "Daemon thread for " + framework.getFrameworkName());
                nonDaemon.setDaemon(false);
                nonDaemon.start();
            }
        }
    }

    /** {@inheritDoc} */
    public int getState() {
        return framework.getState();
    }

    /** {@inheritDoc} */
    public void start(int options) throws BundleException {
        start();
    }

    /**
     * Stops the framework, as {@link Papoose#stop()} says. Before the first initialization, this
     * method does nothing.
     *
     * @throws BundleException if the framework fails to stop
     */
    public void stop() throws BundleException {
        SecurityManager sm = System.getSecurityManager();
        if (sm != null) {
            sm.checkPermission(new AdminPermission(this, AdminPermission.EXECUTE));
        }

        try {
            framework.stop();
        } catch (PapooseException pe) {
            throw new BundleException("Unable to stop framework", pe);
        }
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

        Dictionary result = systemBundle().getHeaders();

        return result;
    }

    /**
     * Updates the framework, as {@link Papoose#update()} says. Before the first initialization,
     * this method does nothing.
     *
     * @throws BundleException if the update fails
     */
    public void update() throws BundleException {
        SecurityManager sm = System.getSecurityManager();
        if (sm != null) {
            sm.checkPermission(new AdminPermission(this, AdminPermission.LIFECYCLE));
        }

        try {
            framework.update();
        } catch (PapooseException pe) {
            throw new BundleException("Unable to update framework", pe);
        }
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
        ServiceReference[] result = systemBundle().getRegisteredServices();

        return result;
    }

    /** {@inheritDoc} */
    public ServiceReference[] getServicesInUse() {
        ServiceReference[] result = systemBundle().getServicesInUse();

        return result;
    }

    /** {@inheritDoc} */
    public boolean hasPermission(Object permission) {
        boolean result = systemBundle().hasPermission(permission);

        return result;
    }

    /** {@inheritDoc} */
    public URL getResource(String name) {
        URL result = systemBundle().getResource(name);

        return result;
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Dictionary getHeaders(String locale) {
        Dictionary result = systemBundle().getHeaders(locale);

        return result;
    }

    /**
     * Returns the symbolic name of the system bundle. This method also works before the first
     * initialization.
     *
     * @return the symbolic name of the system bundle
     */
    public String getSymbolicName() {
        return SystemArchiveStore.SYMBOLIC_NAME;
    }

    /** {@inheritDoc} */
    public Class<?> loadClass(String name) throws ClassNotFoundException {
        Class<?> result = systemBundle().loadClass(name);

        return result;
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Enumeration getResources(String name) throws IOException {
        Enumeration result = systemBundle().getResources(name);

        return result;
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Enumeration getEntryPaths(String path) {
        Enumeration result = systemBundle().getEntryPaths(path);

        return result;
    }

    /** {@inheritDoc} */
    public URL getEntry(String path) {
        URL result = systemBundle().getEntry(path);

        return result;
    }

    /** {@inheritDoc} */
    public long getLastModified() {
        long result = systemBundle().getLastModified();

        return result;
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Enumeration findEntries(String path, String filePattern, boolean recurse) {
        Enumeration result = systemBundle().findEntries(path, filePattern, recurse);

        return result;
    }

    /**
     * Returns the bundle context of the system bundle of the current initialization.
     *
     * @return the bundle context, or {@code null} if the framework is not in the {@code STARTING},
     *     {@code ACTIVE} or {@code STOPPING} state
     */
    public BundleContext getBundleContext() {
        int state = framework.getState();
        if ((state & (STARTING | ACTIVE | STOPPING)) == 0) {
            return null;
        }

        BundleController current = framework.getBundleManager().getBundle(0);
        if (current == null) {
            return null;
        }

        return current.getBundleContext();
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Map getSignerCertificates(int signersType) {
        Map result = systemBundle().getSignerCertificates(signersType);

        return result;
    }

    /** {@inheritDoc} */
    public Version getVersion() {
        Version result = systemBundle().getVersion();

        return result;
    }

    /**
     * Checks that the caller has {@link AdminPermission#EXECUTE} for the framework and {@link
     * AllPermission}, if a security manager is installed.
     *
     * @throws SecurityException if the caller does not have a permission
     */
    private void checkExecute() {
        SecurityManager sm = System.getSecurityManager();
        if (sm != null) {
            sm.checkPermission(new AdminPermission(this, AdminPermission.EXECUTE));
            sm.checkPermission(new AllPermission());
        }
    }

    /**
     * Returns the system bundle of the current initialization. After a stop, this method returns
     * the system bundle of the last initialization.
     *
     * @return the system bundle
     * @throws IllegalStateException if the framework was never initialized
     */
    private BundleController systemBundle() {
        BundleController current = framework.getBundleManager().getBundle(0);
        if (current != null) {
            return current;
        }

        BundleController last = framework.getLastSystemBundle();
        if (last == null) {
            throw new IllegalStateException("Framework has not been initialized");
        }

        return last;
    }

    @Override
    public String toString() {
        return framework.toString();
    }
}
