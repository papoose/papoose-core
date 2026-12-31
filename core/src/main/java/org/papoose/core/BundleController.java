// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.AdminPermission;
import org.osgi.framework.AllServiceListener;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.BundleListener;
import org.osgi.framework.Constants;
import org.osgi.framework.Filter;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.FrameworkListener;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.SynchronousBundleListener;
import org.osgi.framework.Version;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.spi.BundleStore;
import org.papoose.core.util.AttributeUtils;
import org.papoose.core.util.I18nUtils;
import org.papoose.core.util.SecurityUtils;
import org.papoose.core.util.SerialExecutor;
import org.papoose.core.util.Util;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.security.AccessController;
import java.security.PrivilegedAction;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.jar.Attributes;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The framework implementation of {@link Bundle}. A bundle controller holds the bundle store, the
 * generations, the listeners and the bundle context of one bundle.
 */
public class BundleController implements Bundle {
    private static final String CLASS_NAME = BundleController.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock(true);
    private final Papoose framework;
    private final BundleStore bundleStore;
    private final Map<Integer, Generation> generations = new HashMap<>();
    private Executor serialExecutor;
    private final Set<BundleListener> bundleListeners = new CopyOnWriteArraySet<>();
    private final Set<SynchronousBundleListener> syncBundleListeners = new CopyOnWriteArraySet<>();
    private final Set<FrameworkListener> frameworkListeners = new CopyOnWriteArraySet<>();
    private final Set<ServiceListenerWithFilter> serviceListeners = new CopyOnWriteArraySet<>();
    private final Set<ServiceListenerWithFilter> allServiceListeners = new CopyOnWriteArraySet<>();

    private volatile BundleContextProxy bundleContext;
    private volatile Generation currentGeneration;
    private volatile BundleActivator bundleActivator;
    private volatile Dictionary<String, String> uninstalledHeaders;

    /**
     * Creates a bundle controller.
     *
     * @param framework the framework instance
     * @param bundleStore the bundle store of the bundle
     */
    public BundleController(Papoose framework, BundleStore bundleStore) {
        assert framework != null;
        assert bundleStore != null;

        this.framework = framework;
        this.bundleStore = bundleStore;
    }

    Set<BundleListener> getBundleListeners() {
        return bundleListeners;
    }

    Set<SynchronousBundleListener> getSyncBundleListeners() {
        return syncBundleListeners;
    }

    Set<FrameworkListener> getFrameworkListeners() {
        return frameworkListeners;
    }

    Set<ServiceListenerWithFilter> getServiceListeners() {
        return serviceListeners;
    }

    Set<ServiceListenerWithFilter> getAllServiceListeners() {
        return allServiceListeners;
    }

    Papoose getFramework() {
        return framework;
    }

    BundleStore getBundleStore() {
        return bundleStore;
    }

    /**
     * Returns the queue for bundle events and framework events. The queue logs rejected deliveries.
     */
    synchronized Executor getSerialExecutor() {
        if (serialExecutor == null) {
            SerialExecutor queue = new SerialExecutor(framework.getExecutorService());
            serialExecutor =
                    delivery -> {
                        try {
                            queue.execute(delivery);
                        } catch (RejectedExecutionException rejected) {
                            LOGGER.log(
                                    Level.WARNING,
                                    "The executor rejected an event delivery",
                                    rejected);
                        }
                    };
        }

        return serialExecutor;
    }

    Map<Integer, Generation> getGenerations() {
        return generations;
    }

    Generation getCurrentGeneration() {
        return currentGeneration;
    }

    void setCurrentGeneration(Generation currentGeneration) {
        try {
            lock.readLock().lockInterruptibly();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return;
        }

        try {
            this.currentGeneration = currentGeneration;
        } finally {
            lock.readLock().unlock();
        }
    }

    BundleActivator getBundleActivator() {
        return bundleActivator;
    }

    void setBundleActivator(BundleActivator bundleActivator) {
        this.bundleActivator = bundleActivator;
    }

    /** {@inheritDoc} */
    public int getState() {
        return getCurrentGeneration().getState();
    }

    /** {@inheritDoc} */
    public void start() throws BundleException {
        start(0);
    }

    /** {@inheritDoc} */
    public void start(int options) throws BundleException {
        SecurityUtils.checkAdminPermission(this, AdminPermission.EXECUTE);

        try {
            lock.readLock().lockInterruptibly();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new BundleException("Request for start interrupted", ie);
        }

        try {
            if (!(currentGeneration instanceof BundleGeneration)) {
                throw new BundleException("Cannot start fragment or extension bundle");
            }

            if (currentGeneration.getState() == UNINSTALLED) {
                throw new IllegalStateException("This bundle is uninstalled");
            }

            Papoose framework = getFramework();
            BundleGeneration bundleGeneration = (BundleGeneration) currentGeneration;

            framework.requestStart(bundleGeneration, options);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** {@inheritDoc} */
    public void stop(int options) throws BundleException {
        SecurityUtils.checkAdminPermission(this, AdminPermission.EXECUTE);

        Lock changeLock;
        try {
            changeLock = lockForChange();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new BundleException("Request for stop interrupted", ie);
        }

        try {
            if (currentGeneration.getState() == UNINSTALLED) {
                throw new IllegalStateException("This bundle is uninstalled");
            }

            if (holdsOnlyReadLock() && isResolvedForStart()) {
                throw new BundleException(
                        "Unable to stop a bundle before its activation",
                        BundleException.STATECHANGE_ERROR);
            }

            if (!(currentGeneration instanceof BundleGeneration)) {
                throw new BundleException("Cannot stop fragment or extension bundle");
            }

            Papoose framework = getFramework();
            BundleGeneration bundleGeneration = (BundleGeneration) currentGeneration;

            framework.requestStop(bundleGeneration, options);
        } finally {
            changeLock.unlock();
        }
    }

    /** {@inheritDoc} */
    public void stop() throws BundleException {
        stop(0);
    }

    /** {@inheritDoc} */
    public void update() throws BundleException {
        update(null);
    }

    /** {@inheritDoc} */
    public void update(InputStream inputStream) throws BundleException {
        SecurityUtils.checkAdminPermission(this, AdminPermission.LIFECYCLE);

        Lock changeLock;
        try {
            changeLock = lockForChange();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new BundleException("Request for update interrupted", ie);
        }

        try {
            if (currentGeneration.getState() == UNINSTALLED) {
                throw new IllegalStateException("This bundle is uninstalled");
            }

            BundleManager bundleManager = getFramework().getBundleManager();

            bundleManager.update(this, inputStream);
        } finally {
            changeLock.unlock();
        }
    }

    /** {@inheritDoc} */
    public void uninstall() throws BundleException {
        SecurityUtils.checkAdminPermission(this, AdminPermission.LIFECYCLE);

        Lock changeLock;
        try {
            changeLock = lockForChange();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new BundleException("Request for update interrupted", ie);
        }

        try {
            if (currentGeneration.getState() == UNINSTALLED) {
                throw new IllegalStateException("This bundle is uninstalled");
            }

            if (holdsOnlyReadLock() && (!isLockedGeneration() || isResolvedForStart())) {
                throw new BundleException(
                        "Unable to uninstall a bundle while the thread uses it",
                        BundleException.STATECHANGE_ERROR);
            }

            Papoose framework = getFramework();

            framework.getServiceRegistry().ungetService(this);
            framework.getServiceRegistry().unregister(this);

            // A service listener can uninstall this bundle at the UNREGISTERING event.
            if (currentGeneration.getState() == UNINSTALLED) {
                return;
            }

            BundleManager bundleManager = framework.getBundleManager();

            bundleManager.uninstall(this);
        } finally {
            changeLock.unlock();
        }
    }

    /**
     * Takes the lock that a change of this bundle needs. This is the write lock, if the thread does
     * not hold only the read lock. A thread that holds only the read lock can never get the write
     * lock. Such a thread gets the read lock again. No other thread can hold the write lock at the
     * same time, but other threads can hold the read lock.
     *
     * @return the lock, which the caller must unlock
     * @throws InterruptedException if an interrupt stops the wait
     */
    private Lock lockForChange() throws InterruptedException {
        Lock result = holdsOnlyReadLock() ? lock.readLock() : lock.writeLock();
        result.lockInterruptibly();

        return result;
    }

    /**
     * Tells if the calling thread holds the read lock of this bundle, but not the write lock. For
     * example, this is true for the thread that runs {@link #start(int)} or {@link
     * #loadClass(String)}.
     *
     * @return {@code true} if the calling thread holds only the read lock
     */
    boolean holdsOnlyReadLock() {
        return lock.getReadHoldCount() > 0 && !lock.isWriteLockedByCurrentThread();
    }

    /**
     * Tells if the calling thread holds the write lock of the current generation. This is true for
     * the thread that starts or stops this bundle.
     */
    private boolean isLockedGeneration() {
        Generation generation = currentGeneration;

        return generation instanceof BundleGeneration
                && ((BundleGeneration) generation).isWriteLockedByCurrentThread();
    }

    /** Tells if the calling thread resolves this bundle for a start. */
    private boolean isResolvedForStart() {
        return isLockedGeneration() && ((BundleGeneration) currentGeneration).isResolvingForStart();
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Dictionary getHeaders() {
        return getHeaders(null);
    }

    /** {@inheritDoc} */
    public long getBundleId() {
        return bundleStore.getBundleId();
    }

    /** {@inheritDoc} */
    public String getLocation() {
        SecurityUtils.checkAdminPermission(this, AdminPermission.METADATA);

        return bundleStore.getLocation();
    }

    /** {@inheritDoc} */
    public ServiceReference[] getRegisteredServices() {
        if (getState() == UNINSTALLED) {
            throw new IllegalStateException("This bundle is uninstalled");
        }

        return framework.getServiceRegistry().getRegisteredServices(this);
    }

    /** {@inheritDoc} */
    public ServiceReference[] getServicesInUse() {
        if (getState() == UNINSTALLED) {
            throw new IllegalStateException("This bundle is uninstalled");
        }

        return framework.getServiceRegistry().getServicesInUse(this);
    }

    /** {@inheritDoc} */
    public boolean hasPermission(Object object) {
        if (getState() == UNINSTALLED) {
            throw new IllegalStateException("This bundle is uninstalled");
        }

        return getCurrentGeneration().hasPermission(object);
    }

    /** {@inheritDoc} */
    public URL getResource(String name) {
        try {
            SecurityUtils.checkAdminPermission(this, AdminPermission.RESOURCE);
        } catch (SecurityException se) {
            LOGGER.log(Level.WARNING, "Insufficient permission", se);
            return null;
        }

        lock.readLock().lock();

        try {
            if (getState() == UNINSTALLED) {
                throw new IllegalStateException("This bundle is uninstalled");
            }

            Generation currentGeneration = getCurrentGeneration();

            if (currentGeneration instanceof FragmentGeneration) {
                return null;
            }

            if (getState() == Bundle.INSTALLED) {
                getFramework().getBundleManager().resolve(this);
            }

            if (getState() == Bundle.INSTALLED) {
                return currentGeneration.getResource(name);
            } else {
                BundleGeneration bundleGeneration;

                if (currentGeneration instanceof BundleGeneration) {
                    bundleGeneration = (BundleGeneration) currentGeneration;
                } else {
                    bundleGeneration =
                            (BundleGeneration)
                                    getFramework()
                                            .getBundleManager()
                                            .getBundle(0)
                                            .getCurrentGeneration();
                }

                return bundleGeneration.getClassLoader().getResource(name);
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Dictionary getHeaders(String locale) {
        SecurityUtils.checkAdminPermission(this, AdminPermission.METADATA);

        ArchiveStore archiveStore = getCurrentGeneration().getArchiveStore();

        if (locale != null && locale.length() == 0) {
            return AttributeUtils.allocateReadOnlyDictionary(archiveStore.getAttributes());
        }

        Dictionary<String, String> headers = uninstalledHeaders;
        if (headers != null && getState() == UNINSTALLED) {
            return headers;
        }

        return localizedHeaders(locale);
    }

    /**
     * Keeps the headers of the current default locale. After the uninstall of this bundle, {@link
     * #getHeaders(String)} gives these headers for each locale other than the empty locale. Call
     * this method before the framework detaches the fragments and the hosts of this bundle.
     */
    void keepUninstalledHeaders() {
        uninstalledHeaders = localizedHeaders(null);
    }

    private Dictionary<String, String> localizedHeaders(String locale) {
        ArchiveStore archiveStore = getCurrentGeneration().getArchiveStore();
        Attributes attributes = archiveStore.getAttributes();
        String baseName = attributes.getValue(Constants.BUNDLE_LOCALIZATION);
        if (baseName == null) {
            baseName = Constants.BUNDLE_LOCALIZATION_DEFAULT_BASENAME;
        }
        List<ArchiveStore> stores = localizationStores();

        L18nResourceBundle parent = I18nUtils.loadResourceBundle(stores, baseName, null, null);

        Locale defaultLocale = Locale.getDefault();
        for (Locale intermediateLocale : I18nUtils.generateLocaleList(defaultLocale)) {
            parent = I18nUtils.loadResourceBundle(stores, baseName, parent, intermediateLocale);
        }

        if (locale != null) {
            Locale target = I18nUtils.parseLocale(locale);
            if (!target.equals(defaultLocale)) {
                for (Locale intermediateLocale : I18nUtils.generateLocaleList(target)) {
                    parent =
                            I18nUtils.loadResourceBundle(
                                    stores, baseName, parent, intermediateLocale);
                }
            }
        }

        return AttributeUtils.allocateReadOnlyI18nDictionary(attributes, parent);
    }

    /**
     * Returns the archive stores to search for localization entries, in search order. A fragment
     * with hosts searches the host with the highest version, then the fragments of that host. For
     * equal versions, the host with the lowest bundle id wins. A bundle searches its own archive,
     * then its attached fragments. Each other bundle searches only its own archive.
     */
    private List<ArchiveStore> localizationStores() {
        Generation generation = getCurrentGeneration();
        List<ArchiveStore> stores = new ArrayList<>();

        if (generation instanceof FragmentGeneration) {
            BundleGeneration host = localizationHost((FragmentGeneration) generation);
            if (host != null) {
                generation = host;
            }
        }

        stores.add(generation.getArchiveStore());

        if (generation instanceof BundleGeneration) {
            for (FragmentGeneration fragment : ((BundleGeneration) generation).getFragments()) {
                stores.add(fragment.getArchiveStore());
            }
        }

        return stores;
    }

    private static BundleGeneration localizationHost(FragmentGeneration fragment) {
        BundleGeneration result = null;

        for (BundleGeneration host : fragment.getHosts()) {
            if (result == null) {
                result = host;
                continue;
            }

            int order = host.getVersion().compareTo(result.getVersion());
            long hostId = host.getBundleController().getBundleId();
            long resultId = result.getBundleController().getBundleId();
            if (order > 0 || (order == 0 && hostId < resultId)) {
                result = host;
            }
        }

        return result;
    }

    /** {@inheritDoc} */
    public String getSymbolicName() {
        return getCurrentGeneration().getSymbolicName();
    }

    /** {@inheritDoc} */
    public Class<?> loadClass(String name) throws ClassNotFoundException {
        try {
            SecurityUtils.checkAdminPermission(this, AdminPermission.CLASS);
        } catch (SecurityException se) {
            LOGGER.log(Level.WARNING, "Insufficient permission", se);
            throw new ClassNotFoundException("Insufficient permission", se);
        }

        lock.readLock().lock();

        try {
            if (getState() == UNINSTALLED) {
                throw new IllegalStateException("This bundle is uninstalled");
            }

            if (getState() == Bundle.INSTALLED) {
                getFramework().getBundleManager().resolve(this);
            }

            Generation currentGeneration = getCurrentGeneration();

            if (getState() == Bundle.INSTALLED) {
                //noinspection ThrowableInstanceNeverThrown
                getFramework()
                        .getBundleManager()
                        .fireFrameworkEvent(
                                new FrameworkEvent(
                                        FrameworkEvent.ERROR,
                                        this,
                                        new BundleException("Unable to resolve bundle")));
                throw new ClassNotFoundException("Unable to resolve bundle");
            } else {
                BundleGeneration bundleGeneration;

                if (currentGeneration instanceof BundleGeneration) {
                    bundleGeneration = (BundleGeneration) currentGeneration;
                } else if (currentGeneration instanceof FragmentGeneration) {
                    throw new ClassNotFoundException("A fragment bundle cannot load classes");
                } else {
                    bundleGeneration =
                            (BundleGeneration)
                                    getFramework()
                                            .getBundleManager()
                                            .getBundle(0)
                                            .getCurrentGeneration();
                }

                return bundleGeneration.getClassLoader().loadClass(name);
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Enumeration getResources(String name) throws IOException {
        try {
            SecurityUtils.checkAdminPermission(this, AdminPermission.RESOURCE);

        } catch (SecurityException se) {
            LOGGER.log(Level.WARNING, "Insufficient permission", se);
            return null;
        }

        lock.readLock().lock();

        try {
            if (getState() == UNINSTALLED) {
                throw new IllegalStateException("This bundle is uninstalled");
            }

            Generation currentGeneration = getCurrentGeneration();

            if (currentGeneration instanceof FragmentGeneration) {
                return null;
            }

            if (getState() == Bundle.INSTALLED) {
                getFramework().getBundleManager().resolve(this);
            }

            if (getState() == Bundle.INSTALLED) {
                return nullIfEmpty(currentGeneration.getResources(name));
            } else {
                BundleGeneration bundleGeneration;

                if (currentGeneration instanceof BundleGeneration) {
                    bundleGeneration = (BundleGeneration) currentGeneration;
                } else {
                    bundleGeneration =
                            (BundleGeneration)
                                    getFramework()
                                            .getBundleManager()
                                            .getBundle(0)
                                            .getCurrentGeneration();
                }

                Enumeration<URL> resources = bundleGeneration.getClassLoader().findResources(name);

                return nullIfEmpty(resources);
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    private static Enumeration<URL> nullIfEmpty(Enumeration<URL> resources) {
        if (resources == null || !resources.hasMoreElements()) {
            return null;
        }

        return resources;
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Enumeration getEntryPaths(String path) {
        lock.readLock().lock();

        try {
            SecurityUtils.checkAdminPermission(this, AdminPermission.RESOURCE);

            if (getState() == UNINSTALLED) {
                throw new IllegalStateException("This bundle is uninstalled");
            }

            Enumeration<URL> result =
                    getCurrentGeneration().getArchiveStore().findEntries(path, "*", true, false);
            if (result == null) {
                result = Collections.enumeration(Collections.<URL>emptySet());
            }
            final Enumeration<URL> enumeration = result;
            return new Enumeration<String>() {
                public boolean hasMoreElements() {
                    return enumeration.hasMoreElements();
                }

                public String nextElement() {
                    URL url = enumeration.nextElement();
                    String path = url.getPath();

                    return path.substring(1, path.length());
                }
            };
        } catch (SecurityException se) {
            LOGGER.log(Level.WARNING, "Insufficient permission", se);
            return null;
        } finally {
            lock.readLock().unlock();
        }
    }

    /** {@inheritDoc} */
    public URL getEntry(String name) {
        lock.readLock().lock();

        try {
            SecurityUtils.checkAdminPermission(this, AdminPermission.RESOURCE);

            if (getState() == UNINSTALLED) {
                throw new IllegalStateException("This bundle is uninstalled");
            }

            String path = "";
            String file = name;

            if (name.contains("/")) {
                path = name.substring(0, name.lastIndexOf('/'));
                file = name.substring(name.lastIndexOf('/') + 1, name.length());
            }

            ArchiveStore archiveStore = getCurrentGeneration().getArchiveStore();
            Enumeration<URL> entries = archiveStore.findEntries(path, file, true, false);
            if (entries == null) {
                return null;
            }

            // In a signed bundle, only a name with a final slash gives such a directory.
            while (entries.hasMoreElements()) {
                URL entry = entries.nextElement();
                String entryName = entry.getPath().substring(1);
                if (name.endsWith("/")
                        || !entryName.endsWith("/")
                        || !archiveStore.isUnverifiedDirectory(entryName)) {
                    return entry;
                }
            }

            return null;
        } catch (SecurityException se) {
            LOGGER.log(Level.WARNING, "Insufficient permission", se);
            return null;
        } finally {
            lock.readLock().unlock();
        }
    }

    /** {@inheritDoc} */
    public long getLastModified() {
        return getBundleStore().getLastModified();
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Enumeration findEntries(String path, String filePattern, boolean recurse) {
        try {
            SecurityUtils.checkAdminPermission(this, AdminPermission.RESOURCE);
        } catch (SecurityException se) {
            LOGGER.log(Level.WARNING, "Insufficient permission", se);
            return null;
        }

        lock.readLock().lock();

        try {
            if (getState() == Bundle.INSTALLED) {
                getFramework().getBundleManager().resolve(this);
            }

            Generation currentGeneration = getCurrentGeneration();
            List<URL> entries = new ArrayList<>();

            Enumeration<URL> enumeration =
                    currentGeneration
                            .getArchiveStore()
                            .findEntries(path, filePattern, true, recurse);

            if (enumeration != null) {
                while (enumeration.hasMoreElements()) {
                    entries.add(enumeration.nextElement());
                }
            }

            if (currentGeneration instanceof BundleGeneration) {
                BundleGeneration bundleGeneration = (BundleGeneration) currentGeneration;

                for (FragmentGeneration fragment : bundleGeneration.getFragments()) {
                    enumeration =
                            fragment.getArchiveStore()
                                    .findEntries(path, filePattern, true, recurse);

                    if (enumeration != null) {
                        while (enumeration.hasMoreElements()) {
                            entries.add(enumeration.nextElement());
                        }
                    }
                }
            }

            return entries.isEmpty() ? null : Collections.enumeration(entries);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** {@inheritDoc} */
    public BundleContext getBundleContext() {
        SecurityUtils.checkAdminPermission(this, AdminPermission.CONTEXT);

        lock.readLock().lock();

        try {
            if (getState() < Bundle.STARTING) {
                return null;
            }

            if (bundleContext == null) {
                bundleContext = new BundleContextProxy(this);
            }

            return bundleContext;
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Returns the signers of the current generation of this bundle. A signer is in the result only
     * if it signs all resources of the bundle with a valid signature. {@link
     * Bundle#SIGNERS_TRUSTED} keeps only the signers whose chain the trust manager of the framework
     * trusts.
     *
     * @param signersType {@link Bundle#SIGNERS_ALL} or {@link Bundle#SIGNERS_TRUSTED}
     * @return a new map from the certificate of each signer to a new list of its certificate chain,
     *     signer certificate first. The map is empty if the bundle is unsigned.
     * @throws IllegalArgumentException if {@code signersType} is not {@link Bundle#SIGNERS_ALL} or
     *     {@link Bundle#SIGNERS_TRUSTED}
     */
    @SuppressWarnings("rawtypes")
    public Map getSignerCertificates(int signersType) {
        if (signersType != SIGNERS_ALL && signersType != SIGNERS_TRUSTED) {
            throw new IllegalArgumentException("Unknown signers type " + signersType);
        }

        lock.readLock().lock();

        try {
            ArchiveStore archiveStore = getCurrentGeneration().getArchiveStore();
            List<List<X509Certificate>> chains = archiveStore.getSignerChains();

            if (signersType == SIGNERS_TRUSTED) {
                chains = SecurityUtils.getTrustedChains(chains, framework.getTrustManager());
            }

            Map<X509Certificate, List<X509Certificate>> result = new HashMap<>();
            for (List<X509Certificate> chain : chains) {
                result.put(chain.get(0), new ArrayList<>(chain));
            }

            return result;
        } finally {
            lock.readLock().unlock();
        }
    }

    /** {@inheritDoc} */
    public Version getVersion() {
        return getCurrentGeneration().getVersion();
    }

    /**
     * Records the autostart setting in the bundle store. The store operation has the permissions of
     * the framework, not of the caller.
     *
     * @param setting the autostart setting
     */
    void setAutostart(AutostartSetting setting) {
        if (System.getSecurityManager() == null) {
            bundleStore.setAutoStart(setting);
            return;
        }

        Papoose framework = getFramework();
        AccessController.doPrivileged(
                (PrivilegedAction<Void>)
                        () -> {
                            bundleStore.setAutoStart(setting);
                            return null;
                        },
                framework.getAcc());
    }

    /**
     * Records the autostart setting for the options of a start. {@link Bundle#START_TRANSIENT}
     * keeps the setting. Otherwise, {@link Bundle#START_ACTIVATION_POLICY} gives {@link
     * AutostartSetting#ACTIVATION_POLICY}, and no option gives {@link AutostartSetting#EAGER}.
     *
     * @param options the options of {@link Bundle#start(int)}
     */
    void recordAutostart(int options) {
        if ((options & START_TRANSIENT) != 0) {
            return;
        }

        if ((options & START_ACTIVATION_POLICY) != 0) {
            setAutostart(AutostartSetting.ACTIVATION_POLICY);
        } else {
            setAutostart(AutostartSetting.EAGER);
        }
    }

    AutostartSetting getAutostartSetting() {
        return bundleStore.getAutostart();
    }

    ServiceRegistration registerService(
            String[] clazzes, Object service, Dictionary<String, ?> properties) {

        return framework.getServiceRegistry().registerService(this, clazzes, service, properties);
    }

    ServiceReference[] getServiceReferences(BundleContext context, String clazz, String filter)
            throws InvalidSyntaxException {

        return framework.getServiceRegistry().getServiceReferences(this, context, clazz, filter);
    }

    ServiceReference[] getAllServiceReferences(BundleContext context, String clazz, String filter)
            throws InvalidSyntaxException {

        return framework.getServiceRegistry().getAllServiceReferences(context, clazz, filter);
    }

    ServiceReference getServiceReference(BundleContext context, String clazz) {

        return framework.getServiceRegistry().getServiceReference(this, context, clazz);
    }

    Object getService(ServiceReference serviceReference) {

        return framework.getServiceRegistry().getService(this, serviceReference);
    }

    boolean ungetService(ServiceReference serviceReference) {

        return framework.getServiceRegistry().ungetService(this, serviceReference);
    }

    @Override
    public String toString() {
        return "["
                + getBundleId()
                + "]:"
                + Util.bundleStateToString(getState())
                + " "
                + getSymbolicName()
                + " - "
                + getCurrentGeneration().getVersion()
                + "/"
                + getGenerations().size();
    }

    void addBundleListener(BundleListener bundleListener) {
        if (bundleListener instanceof SynchronousBundleListener) {
            SecurityUtils.checkAdminPermission(this, AdminPermission.LISTENER);

            syncBundleListeners.add((SynchronousBundleListener) bundleListener);
        } else {
            bundleListeners.add(bundleListener);
        }
    }

    @SuppressWarnings({"SuspiciousMethodCalls"})
    void removeBundleListener(BundleListener bundleListener) {
        if (bundleListener instanceof SynchronousBundleListener) {
            SecurityUtils.checkAdminPermission(this, AdminPermission.LISTENER);

            syncBundleListeners.remove(bundleListener);
        } else {
            bundleListeners.remove(bundleListener);
        }
    }

    void addFrameworkListener(FrameworkListener frameworkListener) {
        frameworkListeners.add(frameworkListener);
    }

    void removeFrameworkListener(FrameworkListener frameworkListener) {
        frameworkListeners.remove(frameworkListener);
    }

    /**
     * Adds a service listener. Each call makes a new registration. If the bundle has the listener
     * already, the method removes the old registration first and calls the {@code removed} method
     * of the listener hooks for it. Then the method calls the {@code added} method of the listener
     * hooks for the new registration. The caller must not hold the registry lock.
     *
     * @param context the bundle context that adds the listener
     * @param serviceListener the listener
     * @param filterString the filter string of the add, or {@code null} for no filter
     * @param filter the parsed filter, or {@code DefaultFilter.TRUE} for no filter
     */
    void addServiceListener(
            BundleContext context,
            ServiceListener serviceListener,
            String filterString,
            Filter filter) {
        Set<ServiceListenerWithFilter> listeners = listenersOf(serviceListener);
        ServiceListenerInfo info = new ServiceListenerInfo(context, filterString);
        ServiceListenerWithFilter registration =
                new ServiceListenerWithFilter(serviceListener, filter, info);
        List<ServiceListenerInfo> added = Collections.singletonList(info);

        ServiceRegistry registry = framework.getServiceRegistry();
        registry.changeServiceListeners(
                () -> {
                    List<ServiceListenerInfo> replaced =
                            takeServiceListener(listeners, serviceListener, registration);
                    listeners.add(registration);

                    return replaced;
                },
                added);
    }

    /**
     * Removes a service listener. If the bundle has the listener, the method calls the {@code
     * removed} method of the listener hooks for its registration. The caller must not hold the
     * registry lock.
     *
     * @param serviceListener the listener
     */
    void removeServiceListener(ServiceListener serviceListener) {
        Set<ServiceListenerWithFilter> listeners = listenersOf(serviceListener);
        List<ServiceListenerInfo> added = Collections.emptyList();

        ServiceRegistry registry = framework.getServiceRegistry();
        registry.changeServiceListeners(
                () -> takeServiceListener(listeners, serviceListener, null), added);
    }

    /**
     * Returns the registrations of the service listeners of this bundle.
     *
     * @return a new list of the registrations
     */
    List<ServiceListenerInfo> getServiceListenerInfos() {
        List<ServiceListenerInfo> infos = new ArrayList<>();

        for (ServiceListenerWithFilter listener : serviceListeners) {
            infos.add(listener.getInfo());
        }
        for (ServiceListenerWithFilter listener : allServiceListeners) {
            infos.add(listener.getInfo());
        }

        return infos;
    }

    private Set<ServiceListenerWithFilter> listenersOf(ServiceListener serviceListener) {
        return serviceListener instanceof AllServiceListener
                ? allServiceListeners
                : serviceListeners;
    }

    /**
     * Removes the registration of a listener from a set and marks it removed. The caller must hold
     * the registry lock.
     *
     * @param listeners the set that holds the registration
     * @param serviceListener the listener
     * @param replacement the new registration of the listener, or {@code null} if the listener is
     *     not added again
     * @return a new list with the registration, or an empty list if the set has no registration of
     *     the listener
     */
    private static List<ServiceListenerInfo> takeServiceListener(
            Set<ServiceListenerWithFilter> listeners,
            ServiceListener serviceListener,
            ServiceListenerWithFilter replacement) {
        for (ServiceListenerWithFilter listener : listeners) {
            if (listener.wraps(serviceListener)) {
                listeners.remove(listener);
                listener.setReplacement(replacement);

                ServiceListenerInfo info = listener.getInfo();
                info.markRemoved();

                return Collections.singletonList(info);
            }
        }

        return Collections.emptyList();
    }

    /**
     * Removes all listeners of this bundle. The method calls the {@code removed} method of the
     * listener hooks one time for all the service listener registrations. The caller must not hold
     * the registry lock.
     */
    void clearListeners() {
        syncBundleListeners.clear();
        bundleListeners.clear();
        frameworkListeners.clear();

        List<ServiceListenerInfo> added = Collections.emptyList();

        ServiceRegistry registry = framework.getServiceRegistry();
        registry.changeServiceListeners(
                () -> {
                    List<ServiceListenerInfo> removed = getServiceListenerInfos();
                    serviceListeners.clear();
                    allServiceListeners.clear();

                    for (ServiceListenerInfo info : removed) {
                        info.markRemoved();
                    }

                    return removed;
                },
                added);
    }
}
