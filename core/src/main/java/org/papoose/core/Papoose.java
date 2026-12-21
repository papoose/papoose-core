// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.Version;
import org.papoose.core.filter.Parser;
import org.papoose.core.resolver.DefaultResolver;
import org.papoose.core.spi.LocationMapper;
import org.papoose.core.spi.Resolver;
import org.papoose.core.spi.StartManager;
import org.papoose.core.spi.Store;
import org.papoose.core.spi.TrustManager;
import org.papoose.core.util.Util;

import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.security.AccessControlContext;
import java.security.AccessController;
import java.security.Policy;
import java.security.PrivilegedAction;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A Papoose framework instance. Each instance has a framework ID and a framework name that are
 * unique in the JVM.
 */
public final class Papoose {
    /** The value of the {@code org.osgi.framework.version} framework property. */
    public static final String FRAMEWORK_VERSION = "1.5";

    private static final String CLASS_NAME = Papoose.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);

    private static final Properties DEFAULTS = new Properties();

    private static int FRAMEWORK_COUNTER = 0;
    private static final Map<Integer, Reference<Papoose>> FRAMEWORKS_BY_ID =
            new ConcurrentHashMap<>();
    private static final Map<String, Reference<Papoose>> FRAMEWORKS_BY_NAME =
            new ConcurrentHashMap<>();

    private final Object lock = new Object();
    private volatile State state = new Installed();
    private volatile FutureFrameworkEvent futureStop = new FutureFrameworkEvent();
    private final AccessControlContext acc = AccessController.getContext();
    private final ClassLoader classLoader = obtainParentClassLoader();
    private final BundleManager bundleManager;
    private final ServiceRegistry serviceRegistry;
    private final ExecutorService executorService;
    private final Properties clientProperties;
    private final String frameworkName;
    private final int frameworkId;
    private volatile Properties properties;
    private volatile StartManager startManager;
    private volatile int startLevel;
    private volatile String[] bootDelegates = new String[0];
    private volatile ClassLoader bootDelegationParent;
    private volatile boolean shuttingDown;
    private volatile SecurityManager installedSecurityManager;
    private volatile FrameworkPolicy installedPolicy;
    private volatile BundleController systemBundle;
    private volatile Parser parser = new Parser();
    private volatile TrustManager trustManager = new DefaultTrustManager();
    private volatile boolean trustManagerSet;
    private volatile Resolver resolver = new DefaultResolver();
    private final List<Object> bootServices = new ArrayList<>();

    static {
        DEFAULTS.setProperty(Constants.FRAMEWORK_VERSION, FRAMEWORK_VERSION);
        DEFAULTS.setProperty(Constants.FRAMEWORK_VENDOR, "Papoose");

        String language = Locale.getDefault().getLanguage();
        DEFAULTS.setProperty(
                Constants.FRAMEWORK_LANGUAGE, (language.length() == 0 ? "en" : language));

        DEFAULTS.setProperty(Constants.FRAMEWORK_PROCESSOR, System.getProperty("os.arch"));
        DEFAULTS.setProperty(
                Constants.FRAMEWORK_OS_VERSION,
                standardizeVersion(System.getProperty("os.version")));
        DEFAULTS.setProperty(Constants.FRAMEWORK_OS_NAME, System.getProperty("os.name"));
        DEFAULTS.setProperty(
                Constants.FRAMEWORK_EXECUTIONENVIRONMENT,
                executionEnvironment(System.getProperty("java.specification.version")));
        DEFAULTS.setProperty(
                Constants.FRAMEWORK_WINDOWSYSTEM, windowSystem(System.getProperty("os.name")));

        DEFAULTS.setProperty(Constants.SUPPORTS_FRAMEWORK_EXTENSION, Boolean.TRUE.toString());
        DEFAULTS.setProperty(Constants.SUPPORTS_BOOTCLASSPATH_EXTENSION, Boolean.TRUE.toString());
        DEFAULTS.setProperty(Constants.SUPPORTS_FRAMEWORK_FRAGMENT, Boolean.TRUE.toString());
        DEFAULTS.setProperty(Constants.SUPPORTS_FRAMEWORK_REQUIREBUNDLE, Boolean.TRUE.toString());

        DEFAULTS.put(LocationMapper.LOCATION_MANAGER, new DefaultLocationMapper());
    }

    /**
     * Install the store, thread pool and setup a hierarchy of properties.
     *
     * <p>The framework instance gets registered and is accessible via its unique framework id.
     *
     * @param store the bundle store to use
     * @param executorService the thread pool to use
     */
    public Papoose(Store store, ExecutorService executorService) {
        this(null, store, executorService, new Properties());
    }

    /**
     * Install the store, thread pool and setup a hierarchy of properties.
     *
     * <p>The framework instance gets registered and is accessible via its unique framework id.
     *
     * @param store the bundle store to use
     * @param executorService the thread pool to use
     * @param properties the set of framework properties to use
     */
    public Papoose(Store store, ExecutorService executorService, Properties properties) {
        this(null, store, executorService, properties);
    }

    /**
     * Install the store, thread pool and setup a hierarchy of properties.
     *
     * <p>The framework instance gets registered and is accessible via its unique framework id.
     *
     * @param frameworkName the name of this framework instance. It must be unique for the JVM that
     *     is has been instantiated and it must be follow the same format as a bundle symbolic name.
     * @param store the bundle store to use
     * @param executorService the thread pool to use
     */
    public Papoose(String frameworkName, Store store, ExecutorService executorService) {
        this(frameworkName, store, executorService, new Properties());
    }

    /**
     * Install the store, thread pool and setup a hierarchy of properties.
     *
     * <p>The framework instance gets registered and is accessible via its unique framework id.
     *
     * @param frameworkName the name of this framework instance. It must be unique for the JVM that
     *     is has been instantiated and it must be follow the same format as a bundle symbolic name.
     * @param store the bundle store to use
     * @param executorService the thread pool to use
     * @param properties the set of framework properties to use
     */
    public Papoose(
            String frameworkName,
            Store store,
            ExecutorService executorService,
            Properties properties) {
        if (store == null) {
            throw new IllegalArgumentException("store is null");
        }
        if (executorService == null) {
            throw new IllegalArgumentException("threadPool is null");
        }

        synchronized (FRAMEWORKS_BY_NAME) {
            Util.ensureUrlHandling();

            this.frameworkId = FRAMEWORK_COUNTER++;

            if (frameworkName == null) {
                this.frameworkName = "org.papoose.framework-" + frameworkId;
            } else {
                this.frameworkName = frameworkName;
            }

            if (FRAMEWORKS_BY_NAME.containsKey(this.frameworkName)) {
                throw new IllegalArgumentException(
                        "Papoose instance with framework name "
                                + this.frameworkName
                                + " already registered");
            }

            FRAMEWORKS_BY_ID.put(this.frameworkId, new WeakReference<>(this));
            FRAMEWORKS_BY_NAME.put(this.frameworkName, new WeakReference<>(this));
        }

        this.bundleManager = new BundleManager(this, store);
        this.startManager = new DefaultStartManager(bundleManager);
        this.serviceRegistry = new ServiceRegistry(this);
        this.executorService = executorService;
        this.clientProperties = properties;
        this.properties = assembleProperties(properties);
        this.bootDelegationParent = obtainBootDelegationParent(null);

        String startLevelValue =
                properties.getProperty(PapooseConstants.PAPOOSE_FRAMEWORK_START_LEVEL, "1");
        try {
            this.startLevel = Integer.parseInt(startLevelValue);
        } catch (NumberFormatException nfe) {
            LOGGER.log(
                    Level.WARNING,
                    "Unable to set start level using value " + startLevelValue + " defaulting to 1",
                    nfe);
            this.startLevel = 1;
        }

        if (LOGGER.isLoggable(Level.CONFIG)) {
            LOGGER.config("Framework name: " + frameworkName);
            LOGGER.config("Framework ID: " + frameworkId);
            LOGGER.config("Framework store: " + store);
            LOGGER.config("Framework executor service: " + executorService);
            LOGGER.config("Framework properties: " + this.properties);
        }
    }

    AccessControlContext getAcc() {
        return acc;
    }

    /**
     * Returns the parent class loader of the bundle class loaders. This is the context class loader
     * of the thread that created this framework instance. If that thread had no context class
     * loader, this is the class loader of the framework classes. If the bootstrap class loader has
     * the framework classes, this is a class loader that has only the classes of the bootstrap
     * class loader.
     *
     * @return the parent class loader of the bundle class loaders
     */
    public ClassLoader getClassLoader() {
        return classLoader;
    }

    private static ClassLoader obtainParentClassLoader() {
        ClassLoader contextClassLoader = Thread.currentThread().getContextClassLoader();
        if (contextClassLoader != null) {
            return contextClassLoader;
        }

        ClassLoader frameworkClassLoader = Papoose.class.getClassLoader();
        if (frameworkClassLoader != null) {
            return frameworkClassLoader;
        }

        PrivilegedAction<ClassLoader> create = BootstrapClassLoader::new;

        return AccessController.doPrivileged(create);
    }

    /** A class loader that has only the classes of the bootstrap class loader. */
    private static final class BootstrapClassLoader extends ClassLoader {
        BootstrapClassLoader() {
            super(null);
        }
    }

    /**
     * Returns the class loader that a bundle class loader asks first for the {@code java.*}
     * packages and for the packages of the boot delegation entries. The {@code
     * org.osgi.framework.bundle.parent} property sets this class loader when the framework
     * initializes. Before the first initialization, this is the class loader of the {@code boot}
     * value.
     *
     * @return the boot delegation parent
     */
    ClassLoader getBootDelegationParent() {
        return bootDelegationParent;
    }

    /**
     * Returns the class loader for a value of the {@code org.osgi.framework.bundle.parent}
     * property.
     *
     * <ul>
     *   <li>{@code ext}: the parent of the system class loader
     *   <li>{@code app}: the system class loader
     *   <li>{@code framework}: the class loader of the framework classes
     *   <li>{@code boot}, no value and each other value: the platform class loader on Java 9 and
     *       later, else a class loader that has only the classes of the bootstrap class loader
     * </ul>
     *
     * <p>If the result is the bootstrap class loader, the method returns a class loader that has
     * only the classes of the bootstrap class loader.
     *
     * @param type the value of the property, or {@code null}
     * @return the class loader
     */
    private static ClassLoader obtainBootDelegationParent(String type) {
        PrivilegedAction<ClassLoader> obtain =
                () -> {
                    ClassLoader result = null;
                    if (Constants.FRAMEWORK_BUNDLE_PARENT_EXT.equals(type)) {
                        ClassLoader systemClassLoader = ClassLoader.getSystemClassLoader();
                        result = systemClassLoader.getParent();
                    } else if (Constants.FRAMEWORK_BUNDLE_PARENT_APP.equals(type)) {
                        result = ClassLoader.getSystemClassLoader();
                    } else if (Constants.FRAMEWORK_BUNDLE_PARENT_FRAMEWORK.equals(type)) {
                        result = Papoose.class.getClassLoader();
                    } else {
                        result = obtainPlatformClassLoader();
                    }

                    return result == null ? new BootstrapClassLoader() : result;
                };

        return AccessController.doPrivileged(obtain);
    }

    /**
     * Returns the platform class loader. The method finds {@code
     * ClassLoader.getPlatformClassLoader()} by reflection.
     *
     * @return the platform class loader, or {@code null} on Java 8
     */
    private static ClassLoader obtainPlatformClassLoader() {
        Method method;
        try {
            method = ClassLoader.class.getMethod("getPlatformClassLoader");
        } catch (NoSuchMethodException nsme) {
            LOGGER.log(Level.FINEST, "No platform class loader", nsme);
            return null;
        }

        try {
            return (ClassLoader) method.invoke(null);
        } catch (IllegalAccessException | InvocationTargetException e) {
            LOGGER.log(Level.WARNING, "Unable to obtain the platform class loader", e);
            return null;
        }
    }

    /**
     * Returns the default value of the {@code org.osgi.framework.executionenvironment} property for
     * a Java specification version. The value names each execution environment that the Java
     * version gives, from {@code OSGi/Minimum-1.0} to {@code JavaSE-N}.
     *
     * @param specificationVersion the value of the {@code java.specification.version} system
     *     property, for example {@code 1.8} or {@code 17}
     * @return a comma separated list of execution environment names
     */
    static String executionEnvironment(String specificationVersion) {
        StringBuilder builder =
                new StringBuilder(
                        "OSGi/Minimum-1.0,OSGi/Minimum-1.1,OSGi/Minimum-1.2,JRE-1.1,"
                                + "J2SE-1.2,J2SE-1.3,J2SE-1.4,J2SE-1.5");

        int version = javaVersion(specificationVersion);
        for (int i = 6; i <= Math.min(version, 8); i++) {
            builder.append(",JavaSE-1.").append(i);
        }
        for (int i = 9; i <= version; i++) {
            builder.append(",JavaSE-").append(i);
        }

        return builder.toString();
    }

    /**
     * Returns the major Java version of a Java specification version. The method gives 8 for a
     * value that it cannot parse.
     *
     * @param specificationVersion the Java specification version, for example {@code 1.8} or {@code
     *     17}
     * @return the major Java version, for example 8 or 17
     */
    private static int javaVersion(String specificationVersion) {
        String number = specificationVersion;
        if (number.startsWith("1.")) {
            number = number.substring(2);
        }
        int dot = number.indexOf('.');
        if (dot >= 0) {
            number = number.substring(0, dot);
        }

        try {
            return Integer.parseInt(number);
        } catch (NumberFormatException nfe) {
            LOGGER.log(Level.WARNING, "Unable to parse Java version " + specificationVersion, nfe);
            return 8;
        }
    }

    /**
     * Returns the default value of the {@code org.osgi.framework.windowsystem} property for an
     * operating system name.
     *
     * @param osName the value of the {@code os.name} system property
     * @return {@code win32} for Windows, {@code cocoa} for Mac OS X and {@code x11} for each other
     *     operating system
     */
    static String windowSystem(String osName) {
        String name = osName.toLowerCase(Locale.ENGLISH);
        if (name.startsWith("windows")) {
            return "win32";
        }
        if (name.startsWith("mac")) {
            return "cocoa";
        }

        return "x11";
    }

    /**
     * Returns the bundle manager of this framework instance.
     *
     * @return the bundle manager of this framework instance
     */
    public BundleManager getBundleManager() {
        return bundleManager;
    }

    ServiceRegistry getServiceRegistry() {
        return serviceRegistry;
    }

    /**
     * Returns the thread pool of this framework instance.
     *
     * @return the thread pool of this framework instance
     */
    public ExecutorService getExecutorService() {
        return executorService;
    }

    /**
     * Returns the framework name. If the constructor receives no name, the framework name is {@code
     * org.papoose.framework-} followed by the framework ID.
     *
     * @return the framework name
     */
    public String getFrameworkName() {
        return frameworkName;
    }

    /**
     * Returns the framework ID. The framework sets a different ID for each framework instance in
     * the JVM.
     *
     * @return the framework ID
     */
    public int getFrameworkId() {
        return frameworkId;
    }

    /**
     * Returns the start level that the framework gives to the start manager when the framework
     * starts.
     *
     * @return the start level of the framework
     */
    public int getStartLevel() {
        return startLevel;
    }

    /**
     * Returns the start manager that starts and stops bundles for this framework instance.
     *
     * @return the start manager of this framework instance
     */
    public StartManager getStartManager() {
        return startManager;
    }

    /**
     * Sets the start manager that starts and stops bundles for this framework instance.
     *
     * @param startManager the start manager to use, or {@code null} to use a new {@code
     *     DefaultStartManager}
     * @throws IllegalStateException if the framework is in the {@code STARTING}, {@code STOPPING}
     *     or {@code ACTIVE} state
     */
    public void setStartManager(StartManager startManager) {
        synchronized (lock) {
            if (state.getState() >= Bundle.STARTING) {
                throw new IllegalStateException(
                        "Cannot change start manager after framework has initialzied");
            }

            if (startManager == null) {
                this.startManager = new DefaultStartManager(bundleManager);
            } else {
                this.startManager = startManager;
            }

            if (LOGGER.isLoggable(Level.CONFIG)) {
                LOGGER.config("Framework start manager: " + startManager);
            }
        }
    }

    /**
     * Sets the start level that the framework gives to the start manager when the framework starts.
     * If the framework is in the {@code STARTING}, {@code STOPPING} or {@code ACTIVE} state, this
     * method also logs a warning.
     *
     * @param startLevel the start level. It must be 1 or more.
     * @throws IllegalArgumentException if {@code startLevel} is less than 1
     */
    public void setStartLevel(int startLevel) {
        if (startLevel < 1) {
            throw new IllegalArgumentException("Invalid start level");
        }

        synchronized (lock) {
            if (state.getState() >= Bundle.STARTING) {
                LOGGER.warning("Framework already started, new start level will be ignored");
            }

            this.startLevel = startLevel;

            if (LOGGER.isLoggable(Level.CONFIG)) {
                LOGGER.config("Framework start level: " + startLevel);
            }
        }
    }

    /**
     * Returns a copy of the boot delegation entries. The framework assembles these entries from the
     * {@code org.osgi.framework.bootdelegation} property when it initializes. The framework removes
     * the {@code *} from an entry that ends with {@code .*}. An entry {@code *} stays, and it
     * matches each package.
     *
     * @return a copy of the boot delegation entries
     */
    public String[] getBootDelegates() {
        String[] result = new String[bootDelegates.length];

        System.arraycopy(bootDelegates, 0, result, 0, result.length);

        return result;
    }

    /**
     * Returns whether a boot delegation entry matches a package. The entry {@code *} matches each
     * package. An entry that ends with {@code .} matches each package that starts with the entry.
     * Each other entry matches the package with the same name.
     *
     * @param packageName the name of the package
     * @return {@code true} if an entry matches the package
     */
    boolean isBootDelegated(String packageName) {
        for (String delegate : bootDelegates) {
            if ("*".equals(delegate)
                    || (delegate.endsWith(".") && packageName.startsWith(delegate))
                    || packageName.equals(delegate)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Get the filter parser that this framework instances uses.
     *
     * @return the filter parser that this framework instances uses
     */
    public Parser getParser() {
        return parser;
    }

    /**
     * Set the filter parser for this framework instance to use. This allows one to supply their own
     * approximation comparison algorithm.
     *
     * @param parser the filter parser for this framework instance to use
     * @throws IllegalStateException if framework instance has already started
     * @see Parser
     */
    public void setParser(Parser parser) {
        if (parser == null) {
            throw new IllegalArgumentException("Parser cannot be null");
        }

        synchronized (lock) {
            if (state.getState() >= Bundle.STARTING) {
                throw new IllegalStateException(
                        "Cannot change parser after framework has initialized");
            }

            this.parser = parser;

            if (LOGGER.isLoggable(Level.CONFIG)) {
                LOGGER.config("Framework parser: " + parser);
            }
        }
    }

    /**
     * Returns the trust manager of this framework instance.
     *
     * @return the trust manager of this framework instance
     */
    public TrustManager getTrustManager() {
        return trustManager;
    }

    /**
     * Sets the trust manager of this framework instance. A trust manager that this method sets
     * replaces the trust manager of the {@code org.osgi.framework.trust.repositories} property.
     *
     * @param trustManager the trust manager to use
     * @throws IllegalArgumentException if {@code trustManager} is {@code null}
     * @throws IllegalStateException if the framework is in the {@code STARTING}, {@code STOPPING}
     *     or {@code ACTIVE} state
     */
    public void setTrustManager(TrustManager trustManager) {
        if (trustManager == null) {
            throw new IllegalArgumentException("Trust manager cannot be null");
        }

        synchronized (lock) {
            if (state.getState() >= Bundle.STARTING) {
                throw new IllegalStateException(
                        "Cannot change trust manager after framework has initialized");
            }

            this.trustManager = trustManager;
            this.trustManagerSet = true;

            if (LOGGER.isLoggable(Level.CONFIG)) {
                LOGGER.config("Trust manager: " + trustManager);
            }
        }
    }

    /**
     * Returns the value of a framework property.
     *
     * @param key the key of the property
     * @return the value of the property, or {@code null} if the property has no value
     */
    public Object getProperty(String key) {
        return properties.get(key);
    }

    /**
     * Returns the framework properties. The method returns the properties object of the framework,
     * not a copy.
     *
     * @return the framework properties
     */
    public Properties getProperties() {
        return properties;
    }

    /**
     * Returns the resolver of this framework instance.
     *
     * @return the resolver of this framework instance
     */
    public Resolver getResolver() {
        return resolver;
    }

    /**
     * Sets the resolver of this framework instance.
     *
     * @param resolver the resolver to use
     * @throws IllegalArgumentException if {@code resolver} is {@code null}
     * @throws IllegalStateException if the framework is in the {@code STARTING}, {@code STOPPING}
     *     or {@code ACTIVE} state
     */
    public void setResolver(Resolver resolver) {
        if (resolver == null) {
            throw new IllegalArgumentException("Resolver cannot be null");
        }

        synchronized (lock) {
            if (state.getState() >= Bundle.STARTING) {
                throw new IllegalStateException(
                        "Cannot change resolver after framework has initialized");
            }

            this.resolver = resolver;

            if (LOGGER.isLoggable(Level.CONFIG)) {
                LOGGER.config("Framework resolver: " + resolver);
            }
        }
    }

    /**
     * Get the system bundle context.
     *
     * <p>Somtimes the framework may not be started and so getting a "regular" bundle context would
     * return null. This method will always return the system bundle context.
     *
     * @return the bundle context of the system bundle
     */
    public BundleContext getSystemBundleContext() {
        BundleContext systemBundleContext;

        synchronized (lock) {
            // todo: Do we really need this?
            //            if (state.getState() < Bundle.STARTING) throw new
            // IllegalStateException("Framework has not been initialized");

            BundleManager manager = getBundleManager();

            /*
             * Keep this redundant cast in place. It's a kludgy workaround due to the fact that
             * Equinox bundles v4.0 OSGi R4 spec classes in with its framework. This breaks the
             * Spring OSGi integration tests.
             */
            //noinspection RedundantCast
            BundleController bundle = manager.getBundle(0);
            systemBundleContext = bundle.getBundleContext();
            if (systemBundleContext == null) {
                /*
                 * framework must not have been in a "valid" state to return a bundle context.
                 * Return a hand crafted one instead.
                 */
                systemBundleContext = new BundleContextProxy(bundle);
            }
        }

        return systemBundleContext;
    }

    /**
     * Initializes the framework. In the {@code INSTALLED} and {@code RESOLVED} states, this method
     * starts the bundle store, the resolver, the service registry and the boot level services. It
     * also installs a new system bundle and loads the bundles in the {@code INSTALLED} state. Then
     * this method sets the framework to the {@code STARTING} state.
     *
     * @throws PapooseException if the initialization fails, or if the framework is in an invalid
     *     state
     * @throws SecurityException if the {@code org.osgi.framework.security} property is set and a
     *     security manager is installed
     */
    public void init() throws PapooseException {
        synchronized (lock) {
            state.init();
        }
    }

    /**
     * Stops the boot level services, unregisters the services of the installed bundles, releases
     * the services that they use and removes their listeners. Then this method stops the resolver,
     * unloads the bundles, stops the bundle store and removes the security manager that the
     * framework installed. After this method, the framework must initialize again before it can
     * run.
     *
     * @throws PapooseException if the bundle store fails to stop
     */
    public void destroy() throws PapooseException {
        synchronized (lock) {
            BundleManager manager = getBundleManager();

            stopBootLevelServices();

            for (BundleController bundle : manager.getBundles()) {
                serviceRegistry.unregister(bundle);
                serviceRegistry.ungetService(bundle);
                bundle.clearListeners();
            }

            resolver.stop();

            manager.unloadBundles();

            manager.getStore().stop();

            removeSecurityManager();
        }
    }

    /**
     * Starts the framework. In the {@code INSTALLED}, {@code RESOLVED} and {@code STARTING} states,
     * this method gives the start level to the start manager and sets the framework to the {@code
     * ACTIVE} state. In the {@code INSTALLED} and {@code RESOLVED} states, this method initializes
     * the framework first. The framework is in the {@code STARTING} state while the start manager
     * starts the bundles. If the framework stops during this time, it does not go to the {@code
     * ACTIVE} state. After the framework goes to the {@code ACTIVE} state, it fires a framework
     * {@code STARTED} event.
     *
     * @throws PapooseException if the framework fails to start, or if the framework is in an
     *     invalid state
     * @throws SecurityException if the framework initializes, the {@code
     *     org.osgi.framework.security} property is set and a security manager is installed
     */
    public void start() throws PapooseException {
        synchronized (lock) {
            state.start();
        }
    }

    /**
     * Stops the framework. In the {@code ACTIVE} state, this method sets the framework to the
     * {@code STOPPING} state. The executor service then stops the framework in a different thread.
     * In the {@code STARTING} state, this method stops the framework in the current thread. While
     * {@link #start()} starts the bundles, this method acts as in the {@code ACTIVE} state. A stop
     * sets the start level 0 in the start manager, which stops the bundles. Then the stop destroys
     * the framework, as {@link #destroy()} says, and the framework goes to the {@code RESOLVED}
     * state. In the other states, this method does nothing.
     *
     * @throws PapooseException if the framework fails to stop, or if the framework is in an invalid
     *     state
     */
    public void stop() throws PapooseException {
        synchronized (lock) {
            state.stop();
        }
    }

    /**
     * Updates the framework. In the {@code ACTIVE} state, the executor service stops the framework
     * and then initializes and starts it again in a different thread. In the {@code STARTING}
     * state, this method stops and initializes the framework in the current thread. The stop event
     * of an update is {@code STOPPED_UPDATE}. In the other states, this method does nothing.
     *
     * @throws PapooseException if the update fails, or if the framework is in an invalid state
     */
    public void update() throws PapooseException {
        synchronized (lock) {
            state.update();
        }
    }

    /**
     * Waits until the framework stops. Before the first initialization, the wait has no end.
     *
     * @param timeout the maximum time to wait in milliseconds, or 0 to wait with no limit
     * @return the stop event, or a {@code WAIT_TIMEDOUT} event
     * @throws InterruptedException if an interrupt stops the wait
     */
    FrameworkEvent waitForStop(long timeout) throws InterruptedException {
        if (timeout < 0) {
            throw new IllegalArgumentException("Timeout cannot be negative");
        }

        BundleController systemBundleController = systemBundle;
        FrameworkEvent frameworkEvent;
        try {
            if (timeout == 0) {
                frameworkEvent = futureStop.get();
            } else {
                frameworkEvent = futureStop.get(timeout, TimeUnit.MILLISECONDS);
            }
        } catch (ExecutionException e) {
            frameworkEvent =
                    new FrameworkEvent(FrameworkEvent.ERROR, systemBundleController, e.getCause());
        } catch (TimeoutException e) {
            frameworkEvent =
                    new FrameworkEvent(FrameworkEvent.WAIT_TIMEDOUT, systemBundleController, null);
        }

        return frameworkEvent;
    }

    /**
     * Asks the start manager to start a bundle.
     *
     * @param bundle the bundle generation to start
     * @param options the start options
     * @throws BundleException if the start manager fails to start the bundle
     */
    public void requestStart(BundleGeneration bundle, int options) throws BundleException {
        startManager.start(bundle, options);
    }

    /**
     * Asks the start manager to stop a bundle.
     *
     * @param bundle the bundle generation to stop
     * @param options the stop options
     * @throws BundleException if the start manager fails to stop the bundle
     */
    public void requestStop(BundleGeneration bundle, int options) throws BundleException {
        startManager.stop(bundle, options);
    }

    /**
     * Returns the system bundle of the last initialization. The framework keeps this bundle after a
     * stop.
     *
     * @return the system bundle, or {@code null} before the first initialization
     */
    BundleController getLastSystemBundle() {
        return systemBundle;
    }

    /**
     * Returns whether the framework stops its bundles. A bundle class loader does not activate a
     * lazy bundle while this method returns {@code true}.
     *
     * @return {@code true} from the start of a stop or an update until the next initialization
     */
    boolean isShuttingDown() {
        return shuttingDown;
    }

    private void doInitialize() throws PapooseException {
        BundleManager manager = getBundleManager();

        properties = assembleProperties(clientProperties);

        String security = properties.getProperty(Constants.FRAMEWORK_SECURITY);
        if (security != null && System.getSecurityManager() != null) {
            throw new SecurityException(
                    Constants.FRAMEWORK_SECURITY + " is set and a security manager is installed");
        }

        shuttingDown = false;

        try {
            installSecurityManager(security);

            bootDelegates = parseBootDelegates(properties);

            String parentType = properties.getProperty(Constants.FRAMEWORK_BUNDLE_PARENT);
            bootDelegationParent = obtainBootDelegationParent(parentType);

            String repositories = properties.getProperty(Constants.FRAMEWORK_TRUST_REPOSITORIES);
            if (repositories != null && !trustManagerSet) {
                trustManager = new KeyStoreTrustManager(repositories);
            }

            manager.getStore().start();

            resolver.start(Papoose.this);

            serviceRegistry.start();

            Version version = new Version(properties.getProperty(PapooseConstants.PAPOOSE_VERSION));
            SystemBundleController systemBundleController =
                    (SystemBundleController) manager.installSystemBundle(version);
            systemBundle = systemBundleController;

            startBootLevelServices();

            manager.loadBundles();
        } catch (BundleException | RuntimeException e) {
            LOGGER.log(Level.SEVERE, "Framework startup exception", e);
            removeSecurityManager();
            throw new PapooseException(e);
        } catch (PapooseException pe) {
            removeSecurityManager();
            throw pe;
        }
    }

    /**
     * Returns the boot delegation entries of the {@code org.osgi.framework.bootdelegation}
     * property. The method removes the {@code *} from an entry that ends with {@code .*}.
     *
     * @param properties the framework properties
     * @return the entries, or an empty array if the property is not set
     */
    private static String[] parseBootDelegates(Properties properties) {
        List<String> result = new ArrayList<>();

        String value = properties.getProperty(Constants.FRAMEWORK_BOOTDELEGATION);
        if (value != null) {
            for (String entry : value.split(",")) {
                String delegate = entry.trim();
                if (delegate.endsWith(".*")) {
                    delegate = delegate.substring(0, delegate.length() - 1);
                }
                if (!delegate.isEmpty()) {
                    result.add(delegate);
                }
            }
        }

        return result.toArray(new String[0]);
    }

    /**
     * Installs a new security manager in the VM if the {@code org.osgi.framework.security} property
     * is {@code osgi}. Before the security manager, the method installs a {@link FrameworkPolicy},
     * which grants all permissions to the code that bundle class loaders do not load. For a
     * different value, the method logs a warning and installs no security manager. The caller makes
     * sure that no security manager is installed.
     *
     * @param security the value of the property, or {@code null}
     */
    private void installSecurityManager(String security) {
        if (security == null) {
            return;
        }
        if (!Constants.FRAMEWORK_SECURITY_OSGI.equals(security)) {
            LOGGER.warning("Unsupported " + Constants.FRAMEWORK_SECURITY + " value: " + security);
            return;
        }

        Policy previousPolicy = Policy.getPolicy();
        FrameworkPolicy policy = new FrameworkPolicy(previousPolicy);
        SecurityManager securityManager = new SecurityManager();
        PrivilegedAction<Void> install =
                () -> {
                    Policy.setPolicy(policy);
                    System.setSecurityManager(securityManager);
                    return null;
                };
        AccessController.doPrivileged(install);

        installedPolicy = policy;
        installedSecurityManager = securityManager;
    }

    /**
     * Removes the security manager of the VM if the framework installed it and it is still
     * installed. Then the method installs the policy that was installed before the {@link
     * FrameworkPolicy}, if the framework policy is still installed.
     */
    private void removeSecurityManager() {
        SecurityManager securityManager = installedSecurityManager;
        FrameworkPolicy policy = installedPolicy;
        installedSecurityManager = null;
        installedPolicy = null;

        PrivilegedAction<Void> remove =
                () -> {
                    if (securityManager != null && System.getSecurityManager() == securityManager) {
                        System.setSecurityManager(null);
                    }
                    if (policy != null && Policy.getPolicy() == policy) {
                        Policy.setPolicy(policy.getPrevious());
                    }
                    return null;
                };
        AccessController.doPrivileged(remove);
    }

    private void doStart() throws PapooseException {
        startManager.setStartLevel(startLevel);
    }

    /**
     * Sets the framework to the {@code STARTING} state and starts the bundles through the start
     * manager. Then this method sets the framework to the {@code ACTIVE} state, if the framework is
     * still in the same {@code STARTING} state. After the framework goes to the {@code ACTIVE}
     * state, this method fires a framework {@code STARTED} event. The caller holds the lock.
     *
     * @throws PapooseException if the framework fails to start
     */
    private void startBundles() throws PapooseException {
        Starting starting = new Starting(true);
        state = starting;

        doStart();

        if (state == starting) {
            state = new Active();

            BundleController systemBundleController = systemBundle;
            FrameworkEvent startedEvent =
                    new FrameworkEvent(FrameworkEvent.STARTED, systemBundleController, null);
            BundleManager manager = getBundleManager();
            manager.fireFrameworkEvent(startedEvent);
        }
    }

    /**
     * Sets the framework to the {@code STOPPING} state. The executor service then stops the
     * framework in a different thread, after the current holder of the lock releases it. The caller
     * holds the lock.
     */
    private void submitStop() {
        enterStopping();

        executorService.submit(
                () -> {
                    synchronized (lock) {
                        try {
                            stopFramework(FrameworkEvent.STOPPED);
                        } catch (Throwable throwable) {
                            LOGGER.log(Level.SEVERE, "Problem stopping the framework", throwable);
                        }
                    }
                });
    }

    /**
     * Stops the bundles through the start manager, sets the framework to the {@code RESOLVED} state
     * and destroys the framework. The caller holds the lock and calls {@link #enterStopping()}
     * first.
     *
     * @throws PapooseException if the framework fails to stop
     */
    private void doStop() throws PapooseException {
        startManager.setStartLevel(0);
        serviceRegistry.stop();

        state = new Resolved();

        destroy();
    }

    @Override
    public String toString() {
        return "[" + frameworkId + "]:" + state + " " + frameworkName;
    }

    static Papoose getFramework(Integer frameworkId) {
        Papoose result = FRAMEWORKS_BY_ID.get(frameworkId).get();

        if (result == null) {
            FRAMEWORKS_BY_ID.remove(frameworkId);
        }

        return result;
    }

    static Papoose getFramework(String name) {
        Papoose result = FRAMEWORKS_BY_NAME.get(name).get();

        if (result == null) {
            FRAMEWORKS_BY_NAME.remove(name);
        }

        return result;
    }

    /**
     * Load properties from a stream and close the stream. A failure to read or close the stream is
     * logged, and the properties keep what was read.
     *
     * @param result the properties to load into
     * @param inputStream the stream to load from, or <code>null</code> for none
     */
    static void loadProperties(Properties result, InputStream inputStream) {
        if (inputStream == null) {
            return;
        }

        try {
            result.load(inputStream);
        } catch (IOException ioe) {
            LOGGER.log(Level.WARNING, "Error loading papoose.properties", ioe);
        }
    }

    private Properties assembleProperties(Properties properties) {
        Properties result = new Properties();

        result.putAll(DEFAULTS);

        loadProperties(
                result, Papoose.class.getClassLoader().getResourceAsStream("papoose.properties"));

        if (properties != null) {
            result.putAll(properties);
        }

        result.setProperty("org.papoose.framework.name", this.frameworkName);
        result.setProperty("org.papoose.framework.id", Integer.toString(this.frameworkId));

        return result;
    }

    /**
     * Attempt to convert the OS version from the System properties into a canonical form.
     *
     * @param version the OS version as returned from the System properties
     * @return a canonical form of the OS version
     */
    private static String standardizeVersion(String version) {
        StringBuilder builder = new StringBuilder();
        int i = 0;
        int digits = 0;

        do {
            while (i < version.length() && Character.isDigit(version.charAt(i))) {
                builder.append(version.charAt(i));
                i++;
            }
            if (++digits < 3) {
                if (i < version.length() && version.charAt(i) == '.') {
                    builder.append(version.charAt(i));
                    i++;
                } else {
                    break;
                }
            } else {
                break;
            }
        } while (true);

        return builder.toString();
    }

    private void startBootLevelServices() {
        assert Thread.holdsLock(lock);

        String bootLevelServiceClassKeys =
                (String) getProperty(PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES);
        if (bootLevelServiceClassKeys != null) {
            if (LOGGER.isLoggable(Level.FINEST)) {
                LOGGER.finest(
                        PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES
                                + ": "
                                + bootLevelServiceClassKeys);
            }

            for (String bootLevelServiceClassKey : bootLevelServiceClassKeys.split(",")) {
                startBootLevelService(bootLevelServiceClassKey.trim());
            }
        }
    }

    private void startBootLevelService(String bootLevelServiceClassKey) {
        String bootLevelServiceClassName = (String) getProperty(bootLevelServiceClassKey);
        if (bootLevelServiceClassName != null) {
            if (LOGGER.isLoggable(Level.FINEST)) {
                LOGGER.finest("bootLevelServiceClassName: " + bootLevelServiceClassName);
            }

            try {
                Class<?> bootLevelServiceClass =
                        getClass().getClassLoader().loadClass(bootLevelServiceClassName);
                Object pojo = bootLevelServiceClass.newInstance();

                if (LOGGER.isLoggable(Level.FINEST)) {
                    LOGGER.finest("Starting " + pojo);
                }

                Util.callStart(pojo, this);

                if (LOGGER.isLoggable(Level.FINEST)) {
                    LOGGER.finest("Started " + pojo);
                }

                bootServices.add(pojo);
            } catch (ClassNotFoundException e) {
                FatalError fe =
                        new FatalError("Unable to instantiate " + bootLevelServiceClassName, e);
                LOGGER.throwing(CLASS_NAME, "startBootLevelService", fe);
                throw fe;
            } catch (IllegalAccessException e) {
                FatalError fe =
                        new FatalError("Unable to instantiate " + bootLevelServiceClassName, e);
                LOGGER.throwing(CLASS_NAME, "startBootLevelService", fe);
                throw fe;
            } catch (InstantiationException e) {
                FatalError fe =
                        new FatalError("Unable to instantiate " + bootLevelServiceClassName, e);
                LOGGER.throwing(CLASS_NAME, "startBootLevelService", fe);
                throw fe;
            } catch (NoSuchMethodException e) {
                FatalError fe =
                        new FatalError("Unable to instantiate " + bootLevelServiceClassName, e);
                LOGGER.throwing(CLASS_NAME, "startBootLevelService", fe);
                throw fe;
            } catch (InvocationTargetException e) {
                FatalError fe =
                        new FatalError("Unable to instantiate " + bootLevelServiceClassName, e);
                LOGGER.throwing(CLASS_NAME, "startBootLevelService", fe);
                throw fe;
            }
        }
    }

    private void stopBootLevelServices() {
        assert Thread.holdsLock(lock);

        Object pojo;

        try {
            for (int i = bootServices.size() - 1; 0 <= i; i--) {
                pojo = bootServices.get(i);

                try {
                    if (LOGGER.isLoggable(Level.FINEST)) {
                        LOGGER.finest("Stopping " + pojo);
                    }

                    Util.callStop(pojo);

                    if (LOGGER.isLoggable(Level.FINEST)) {
                        LOGGER.finest("Stopped " + pojo);
                    }
                } catch (NoSuchMethodException e) {
                    FatalError fe = new FatalError("Unable to stop " + pojo, e);
                    LOGGER.throwing(CLASS_NAME, "stopBootLevelServices", fe);
                    throw fe;
                } catch (IllegalAccessException e) {
                    FatalError fe = new FatalError("Unable to stop " + pojo, e);
                    LOGGER.throwing(CLASS_NAME, "stopBootLevelServices", fe);
                    throw fe;
                } catch (InvocationTargetException e) {
                    FatalError fe = new FatalError("Unable to stop " + pojo, e);
                    LOGGER.throwing(CLASS_NAME, "stopBootLevelServices", fe);
                    throw fe;
                }
            }
        } finally {
            bootServices.clear();
        }
    }

    /**
     * Returns the state of the framework as a {@link Bundle} state constant. In an invalid state,
     * this method returns {@code UNINSTALLED}.
     *
     * @return the state of the framework
     */
    public int getState() {
        return state.getState();
    }

    private interface State {
        int getState();

        void init() throws PapooseException;

        void start() throws PapooseException;

        void stop() throws PapooseException;

        void update() throws PapooseException;
    }

    /**
     * Stops the framework in the current thread and completes the stop event of the framework. The
     * caller holds the lock. If the stop fails, the framework goes to an invalid state and the stop
     * event is an {@code ERROR} event.
     *
     * @param eventType the type of the stop event
     * @throws PapooseException if the framework fails to stop
     */
    private void stopFramework(int eventType) throws PapooseException {
        BundleController systemBundleController = getBundleManager().getBundle(0);
        FutureFrameworkEvent stopEvent = futureStop;

        enterStopping();

        try {
            doStop();
        } catch (PapooseException | RuntimeException e) {
            state = new Invalid();
            stopEvent.setFrameworkEvent(
                    new FrameworkEvent(FrameworkEvent.ERROR, systemBundleController, e));
            throw e;
        }

        if (eventType == FrameworkEvent.STOPPED_UPDATE) {
            futureStop = new FutureFrameworkEvent();
        }
        stopEvent.setFrameworkEvent(new FrameworkEvent(eventType, systemBundleController, null));
    }

    /**
     * Turns off lazy activation and sets the framework to the {@code STOPPING} state. Lazy
     * activation stays off until the next initialization.
     */
    private void enterStopping() {
        shuttingDown = true;
        state = new Stopping();
    }

    private class Installed implements State {
        public int getState() {
            return Bundle.INSTALLED;
        }

        public void init() throws PapooseException {
            doInitialize();

            state = new Starting(false);
        }

        public void start() throws PapooseException {
            futureStop = new FutureFrameworkEvent();

            doInitialize();

            startBundles();
        }

        public void stop() throws PapooseException {}

        public void update() throws PapooseException {}

        @Override
        public String toString() {
            return "INSTALLED";
        }
    }

    private class Resolved implements State {
        public int getState() {
            return Bundle.RESOLVED;
        }

        public void init() throws PapooseException {
            doInitialize();

            futureStop = new FutureFrameworkEvent();

            state = new Starting(false);
        }

        public void start() throws PapooseException {
            doInitialize();

            futureStop = new FutureFrameworkEvent();

            startBundles();
        }

        public void stop() throws PapooseException {}

        public void update() throws PapooseException {}

        @Override
        public String toString() {
            return "RESOLVED";
        }
    }

    private final class Starting implements State {
        private final boolean bundlesStarting;

        /**
         * Creates the {@code STARTING} state.
         *
         * @param bundlesStarting {@code true} while the start manager starts the bundles
         */
        private Starting(boolean bundlesStarting) {
            this.bundlesStarting = bundlesStarting;
        }

        public int getState() {
            return Bundle.STARTING;
        }

        public void init() throws PapooseException {}

        public void start() throws PapooseException {
            startBundles();
        }

        public void stop() throws PapooseException {
            if (bundlesStarting) {
                submitStop();
            } else {
                stopFramework(FrameworkEvent.STOPPED);
            }
        }

        public void update() throws PapooseException {
            stopFramework(FrameworkEvent.STOPPED_UPDATE);

            doInitialize();

            state = new Starting(false);
        }

        @Override
        public String toString() {
            return "STARTING";
        }
    }

    private final class Active implements State {
        public int getState() {
            return Bundle.ACTIVE;
        }

        public void init() throws PapooseException {}

        public void start() throws PapooseException {}

        public void stop() throws PapooseException {
            submitStop();
        }

        public void update() throws PapooseException {
            enterStopping();

            executorService.submit(
                    () -> {
                        synchronized (lock) {
                            try {
                                stopFramework(FrameworkEvent.STOPPED_UPDATE);

                                doInitialize();
                                startBundles();
                            } catch (Throwable throwable) {
                                LOGGER.log(
                                        Level.SEVERE,
                                        "Problem stopping and starting (updating) the framework",
                                        throwable);

                                state = new Invalid();

                                FutureFrameworkEvent stopEvent = futureStop;
                                if (!stopEvent.isDone()) {
                                    stopEvent.setFrameworkEvent(
                                            new FrameworkEvent(
                                                    FrameworkEvent.ERROR, systemBundle, throwable));
                                }
                            }
                        }
                    });
        }

        @Override
        public String toString() {
            return "ACTIVE";
        }
    }

    private static final class Stopping implements State {
        public void init() throws PapooseException {}

        public void start() throws PapooseException {}

        public int getState() {
            return Bundle.STOPPING;
        }

        public void stop() throws PapooseException {}

        public void update() throws PapooseException {}

        @Override
        public String toString() {
            return "STOPPING";
        }
    }

    private static final class Invalid implements State {
        public void init() throws PapooseException {
            throw new PapooseException("Framework is in an invalid state");
        }

        public void start() throws PapooseException {
            throw new PapooseException("Framework is in an invalid state");
        }

        public int getState() {
            return Bundle.UNINSTALLED;
        }

        public void stop() throws PapooseException {
            throw new PapooseException("Framework is in an invalid state");
        }

        public void update() throws PapooseException {
            throw new PapooseException("Framework is in an invalid state");
        }

        @Override
        public String toString() {
            return "INVALID";
        }
    }
}
