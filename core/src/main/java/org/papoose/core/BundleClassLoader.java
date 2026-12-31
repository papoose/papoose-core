// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.apache.xbean.classloader.ResourceHandle;
import org.apache.xbean.classloader.ResourceLocation;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.osgi.framework.BundleReference;
import org.osgi.framework.FrameworkEvent;
import org.osgi.service.permissionadmin.PermissionInfo;
import org.papoose.core.descriptions.DynamicDescription;
import org.papoose.core.descriptions.ImportDescription;
import org.papoose.core.descriptions.LazyActivationDescription;
import org.papoose.core.spi.ArchiveStore;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.security.AccessController;
import java.security.CodeSource;
import java.security.PermissionCollection;
import java.security.PrivilegedAction;
import java.security.PrivilegedActionException;
import java.security.PrivilegedExceptionAction;
import java.security.ProtectionDomain;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.Attributes;
import java.util.jar.Manifest;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The class loader of a bundle generation. It loads classes through the wires of the generation,
 * the required bundles, the bound class path and the dynamic imports.
 *
 * <p>This class is registered as parallel capable. The JVM does not lock an instance while it calls
 * {@link #loadClass(String)}.
 */
public class BundleClassLoader extends URLClassLoader implements BundleReference {
    private static final String CLASS_NAME = BundleClassLoader.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private static final List<PermissionInfo> NO_LOCAL_PERMISSIONS = Collections.emptyList();
    private static final URL[] EMPTY_URLS = new URL[0];

    /**
     * The superclasses of the accessor classes that the JVM generates for reflective calls. Java 8
     * has them in {@code sun.reflect}. Java 9 and later have them in {@code jdk.internal.reflect}.
     * The JVM loads the superclass through the class loader of the class that declares the called
     * member.
     */
    private static final Set<String> ACCESSOR_SUPERCLASSES =
            Collections.unmodifiableSet(
                    new HashSet<>(
                            Arrays.asList(
                                    "sun.reflect.ConstructorAccessorImpl",
                                    "sun.reflect.MethodAccessorImpl",
                                    "sun.reflect.SerializationConstructorAccessorImpl",
                                    "jdk.internal.reflect.ConstructorAccessorImpl",
                                    "jdk.internal.reflect.MethodAccessorImpl",
                                    "jdk.internal.reflect.SerializationConstructorAccessorImpl")));

    /**
     * The class loaders that wait for a lazy activation, in the order of detection. The list exists
     * only while the current thread loads a class through a bundle class loader.
     */
    private static final ThreadLocal<List<BundleClassLoader>> DETECTED = new ThreadLocal<>();

    static {
        registerAsParallelCapable();
    }

    private final String name;
    private final Papoose framework;
    private final BundleGeneration bundleGeneration;
    private final Set<Wire> wires;
    private final List<Wire> requiredBundles;
    private final String[] exportedPackages;
    private final List<DynamicDescription> dynamicImports;
    private final List<ResourceLocation> boundClassPath;
    private final Set<ArchiveStore> archiveStores;
    private final Map<String, Package> definedPackages = new ConcurrentHashMap<>();
    private volatile List<PermissionInfo> localPermissions;
    private final Map<FragmentGeneration, List<PermissionInfo>> fragmentLocalPermissions =
            new ConcurrentHashMap<>();
    private volatile Map<ResourceLocation, FragmentGeneration> fragmentLocations =
            Collections.emptyMap();
    private volatile boolean lazyActivation;
    private final AtomicBoolean activating = new AtomicBoolean();

    /**
     * Creates a class loader for a bundle generation. The class loader uses the location of the
     * bundle as its name and the framework class loader as its parent.
     *
     * @param framework the framework instance
     * @param bundleGeneration the bundle generation that owns this class loader
     * @param wires the wires of the imported packages
     * @param requiredBundles the wires to the required bundles
     * @param exportedPackages the names of the packages that the bundle exports
     * @param dynamicImports the dynamic import descriptions of the bundle
     * @param boundClassPath the bound class path of the bundle
     * @param archiveStores the archive stores that {@link #findLibrary(String)} searches for native
     *     libraries
     * @throws BundleException this constructor does not throw this exception
     */
    public BundleClassLoader(
            Papoose framework,
            BundleGeneration bundleGeneration,
            Set<Wire> wires,
            List<Wire> requiredBundles,
            String[] exportedPackages,
            List<DynamicDescription> dynamicImports,
            List<ResourceLocation> boundClassPath,
            Set<ArchiveStore> archiveStores)
            throws BundleException {
        super(EMPTY_URLS, framework.getClassLoader());

        assert wires != null;
        assert requiredBundles != null;
        assert boundClassPath != null;

        this.name = bundleGeneration.getBundleController().getLocation();
        this.framework = framework;
        this.bundleGeneration = bundleGeneration;
        this.wires = new CopyOnWriteArraySet<>(wires);
        this.requiredBundles = requiredBundles;
        this.exportedPackages = exportedPackages == null ? null : exportedPackages.clone();
        this.dynamicImports = Collections.unmodifiableList(dynamicImports);
        this.boundClassPath = boundClassPath;
        this.archiveStores = archiveStores;
    }

    /**
     * Returns the name of this class loader.
     *
     * @return the location of the bundle
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the class name, the name and the URLs of this class loader.
     *
     * @return the string representation of this class loader
     */
    @Override
    public String toString() {
        String className = getClass().getName();
        List<URL> urls = Arrays.asList(getURLs());

        return "[" + className + ": name=" + name + " urls=" + urls + "]";
    }

    /** {@inheritDoc} */
    public Bundle getBundle() {
        return bundleGeneration.getBundleController();
    }

    BundleGeneration getBundleGeneration() {
        return bundleGeneration;
    }

    /**
     * Returns the wires of this class loader. A thread can read the wires while a different thread
     * adds a wire.
     *
     * @return an unmodifiable view of the wires
     */
    public Set<Wire> getWires() {
        return Collections.unmodifiableSet(wires);
    }

    /**
     * Returns the wires to the packages of the required bundles, in search order.
     *
     * @return an unmodifiable view of the wires
     */
    public List<Wire> getRequiredBundles() {
        return Collections.unmodifiableList(requiredBundles);
    }

    /**
     * Returns the names of the packages that the bundle exports.
     *
     * @return a copy of the package names
     */
    public String[] getExportedPackages() {
        String[] result = new String[exportedPackages.length];

        System.arraycopy(exportedPackages, 0, result, 0, result.length);

        return result;
    }

    boolean isLazyActivation() {
        return lazyActivation;
    }

    void setLazyActivation(boolean lazyActivation) {
        this.lazyActivation = lazyActivation;
    }

    /**
     * Loads a class. The boot delegation parent of the framework loads the {@code java.*} classes
     * and is asked first for the classes of the boot delegation entries. If the boot delegation
     * parent does not have such a class, the search continues as {@link #delegateLoadClass(String)}
     * says.
     *
     * <p>The JVM generates accessor classes for reflective calls. If the search does not find a
     * superclass of these classes, the method loads the superclass from the boot class path. This
     * applies for each value of the boot delegation property. If a security manager is installed
     * and the package of the superclass is not boot delegated, a caller without the permission to
     * access the package gets a {@link ClassNotFoundException}. The JVM has this permission when it
     * generates an accessor class.
     *
     * @param className the name of the class
     * @return the class
     * @throws ClassNotFoundException if the class loader cannot find the class
     */
    @Override
    @SuppressWarnings({"EmptyCatchBlock"})
    public Class<?> loadClass(String className) throws ClassNotFoundException {
        ClassLoader bootDelegationParent = framework.getBootDelegationParent();

        if (className.startsWith("java.")) {
            return bootDelegationParent.loadClass(className);
        }

        String packageName = className.substring(0, Math.max(0, className.lastIndexOf('.')));

        if (framework.isBootDelegated(packageName)) {
            try {
                return bootDelegationParent.loadClass(className);
            } catch (ClassNotFoundException doNothing) {
                // The boot delegation parent does not have the class.
            }
        }

        if (ACCESSOR_SUPERCLASSES.contains(className)) {
            return loadAccessorSuperclass(className, packageName);
        }

        return delegateLoadClass(className);
    }

    /**
     * Loads a class with a name in {@link #ACCESSOR_SUPERCLASSES}. A class that a bundle defines
     * has priority over the class of the JVM. After the JVM generates an accessor class, {@link
     * #findLoadedClass(String)} returns the superclass of the JVM. The method then does not search
     * the bundles.
     *
     * <p>The method also loads the class of the JVM after an update or an uninstall of the bundle,
     * and after a stop of the framework.
     *
     * @param className the name of the class
     * @param packageName the name of the package of the class
     * @return the class
     * @throws ClassNotFoundException if no bundle has the class, and the JVM does not have it or a
     *     security manager refuses the access to the package of the JVM
     */
    private Class<?> loadAccessorSuperclass(String className, String packageName)
            throws ClassNotFoundException {
        Class<?> loaded = findLoadedClass(className);
        if (loaded != null && isBootClass(loaded)) {
            return loadFromBootClassPath(className, packageName);
        }

        try {
            Class<?> result = delegateLoadClass(className);
            if (!isBootClass(result)) {
                return result;
            }
        } catch (ClassNotFoundException | RuntimeException e) {
            // No bundle has the class, or the framework cannot search this bundle generation.
            LOGGER.log(Level.FINEST, "Unable to load the accessor superclass from a bundle", e);
        }

        return loadFromBootClassPath(className, packageName);
    }

    private static boolean isBootClass(Class<?> type) {
        PrivilegedAction<ClassLoader> definingLoader = type::getClassLoader;

        return AccessController.doPrivileged(definingLoader) == null;
    }

    /**
     * Loads a class from the boot class path. If a security manager is installed, the caller must
     * have the permission to access the package of the class.
     *
     * @param className the name of the class
     * @param packageName the name of the package of the class
     * @return the class
     * @throws ClassNotFoundException if the boot class path does not have the class, or if the
     *     security manager refuses the access to the package
     */
    private static Class<?> loadFromBootClassPath(String className, String packageName)
            throws ClassNotFoundException {
        SecurityManager securityManager = System.getSecurityManager();
        if (securityManager != null) {
            try {
                securityManager.checkPackageAccess(packageName);
            } catch (SecurityException se) {
                throw new ClassNotFoundException(className, se);
            }
        }

        PrivilegedExceptionAction<Class<?>> bootLoad = () -> Class.forName(className, false, null);
        try {
            return AccessController.doPrivileged(bootLoad);
        } catch (PrivilegedActionException e) {
            throw (ClassNotFoundException) e.getException();
        }
    }

    @Override
    public URL getResource(String resourceName) {
        try {
            Enumeration<URL> enumeration = huntResources(resourceName, true);

            if (enumeration.hasMoreElements()) {
                return enumeration.nextElement();
            }
            return null;
        } catch (IOException ioe) {
            return null;
        }
    }

    /**
     * Finds all the resources with a name in the class space of the bundle, as {@link
     * #findResources(String)} does. The super parent of this class loader is not searched.
     *
     * @param resourceName the name of the resource
     * @return the URLs of the resources, empty if there are none
     */
    @Override
    public Enumeration<URL> getResources(String resourceName) {
        return findResources(resourceName);
    }

    @Override
    public Enumeration<URL> findResources(String resourceName) {
        try {
            return huntResources(resourceName, false);
        } catch (IOException ioe) {
            return Collections.enumeration(Collections.<URL>emptySet());
        }
    }

    private Enumeration<URL> huntResources(String resourceName, boolean stopAtFirst)
            throws IOException {
        if (resourceName.startsWith("/")) {
            resourceName = resourceName.substring(1, resourceName.length());
        }

        ClassLoader bootDelegationParent = framework.getBootDelegationParent();

        if (resourceName.startsWith("java/")) {
            return bootDelegationParent.getResources(resourceName);
        }

        String packagePath = resourceName.substring(0, Math.max(0, resourceName.lastIndexOf('/')));
        String packageName = packagePath.replace('/', '.');

        if (framework.isBootDelegated(packageName)) {
            Enumeration<URL> resources = bootDelegationParent.getResources(resourceName);
            if (resources.hasMoreElements()) {
                return resources;
            }
        }

        Set<BundleClassLoader> visited = newVisited();

        return delegateHuntResources(resourceName, stopAtFirst, visited);
    }

    /**
     * Finds the resources with a name in the class space of the bundle. The method searches the
     * wires of the imported packages, then each required bundle in list order, then the bound class
     * path, and then the dynamic imports. If a wire of an imported package has the package of the
     * resource, the method searches only that wire, and finds no resource if the filters of the
     * wire refuse the resource. The resources of the required bundles come before the resources of
     * the bound class path. If the bundle exports the package, or a required bundle gives the
     * package, the search stops before the dynamic imports.
     *
     * <p>A class loader that is in the visited set gives no resources. The method adds this class
     * loader to the set, and does not search a required bundle whose class loader is in the set.
     *
     * @param resourceName the name of the resource, without a leading {@code /}
     * @param stopAtFirst {@code true} to stop at the first required bundle that has the resource
     * @param visited the class loaders that the current search visited
     * @return the URLs of the resources, empty if there are none
     */
    private Enumeration<URL> delegateHuntResources(
            String resourceName, boolean stopAtFirst, Set<BundleClassLoader> visited) {
        if (!visited.add(this)) {
            return Collections.enumeration(Collections.<URL>emptySet());
        }

        int separator = Math.max(0, resourceName.lastIndexOf('/'));
        String packageName = resourceName.substring(0, separator).replace('/', '.');

        Wire importWire = findWire(wires, packageName);
        if (importWire != null) {
            if (!importWire.validFor(resourceName)) {
                return Collections.enumeration(Collections.<URL>emptySet());
            }

            BundleClassLoader exporter = importWire.getBundleClassLoader();

            return exporter.delegateHuntResources(resourceName, stopAtFirst, visited);
        }

        List<URL> urls = new ArrayList<>();
        for (Wire wire : requiredBundles) {
            BundleClassLoader required = wire.getBundleClassLoader();
            if (visited.contains(required) || !wire.validFor(resourceName)) {
                continue;
            }

            Enumeration<URL> found =
                    required.delegateHuntResources(resourceName, stopAtFirst, visited);
            if (stopAtFirst && found.hasMoreElements()) {
                return found;
            }
            urls.addAll(Collections.list(found));
        }

        for (ResourceLocation location : boundClassPath) {
            ResourceHandle resourceHandle = location.getResourceHandle(resourceName);
            if (resourceHandle != null) {
                urls.add(resourceHandle.getUrl());
            }
        }
        if (!urls.isEmpty()) {
            return Collections.enumeration(urls);
        }

        if (stopsBeforeDynamicImports(packageName)) {
            return Collections.enumeration(Collections.<URL>emptySet());
        }

        Wire dynamicWire = resolveDynamicWire(packageName);
        if (dynamicWire == null || !dynamicWire.validFor(resourceName)) {
            return Collections.enumeration(Collections.<URL>emptySet());
        }

        BundleClassLoader exporter = dynamicWire.getBundleClassLoader();

        return exporter.delegateHuntResources(resourceName, stopAtFirst, visited);
    }

    /**
     * Returns the first wire in a collection that has a package name.
     *
     * @param candidates the wires to search
     * @param packageName the name of the package
     * @return the wire, or {@code null} if no wire has the package name
     */
    private static Wire findWire(Iterable<Wire> candidates, String packageName) {
        for (Wire wire : candidates) {
            if (wire.getPackageName().equals(packageName)) {
                return wire;
            }
        }

        return null;
    }

    @Override
    protected String findLibrary(String libname) {
        String path = null;
        for (ArchiveStore store : archiveStores) {
            if ((path = store.loadLibrary(libname)) != null) {
                break;
            }
        }
        return path;
    }

    /**
     * Loads a class without boot delegation. The method searches these sources in this order:
     *
     * <ol>
     *   <li>the classes that this class loader defined before
     *   <li>the wires of the imported packages
     *   <li>the wires to the required bundles
     *   <li>the bound class path
     *   <li>the dynamic imports
     * </ol>
     *
     * <p>If a wire of an imported package has the package of the class, the method loads the class
     * from that wire only. If the filters of that wire refuse the class, the method throws {@link
     * ClassNotFoundException}. If the bundle exports the package of the class, or a required bundle
     * gives the package, the search stops after the bound class path. For a dynamic import that
     * matches the package, the method asks the bundle manager for a wire. The method adds that wire
     * to the wires of this class loader.
     *
     * @param className the name of the class
     * @return the class
     * @throws ClassNotFoundException if the method cannot find the class
     */
    protected Class<?> delegateLoadClass(String className) throws ClassNotFoundException {
        return delegateLoadClass(className, true);
    }

    /**
     * Loads a class as {@link #delegateLoadClass(String)} does. If {@code searchDynamic} is {@code
     * false}, the search stops before the dynamic imports and the method adds no wire.
     *
     * <p>A class load can start the lazy activation of one or more bundles. Only a class from a
     * package that the activation policy of its bundle includes and does not exclude starts the
     * activation of that bundle. The outermost call on a thread activates these bundles in the
     * reverse order of detection, after the class loads of the thread are complete. At that time,
     * this method holds no class loader lock.
     *
     * @param className the name of the class
     * @param searchDynamic {@code true} to search the dynamic imports
     * @return the class
     * @throws ClassNotFoundException if the method cannot find the class
     */
    protected Class<?> delegateLoadClass(String className, boolean searchDynamic)
            throws ClassNotFoundException {
        Set<BundleClassLoader> visited = newVisited();

        return delegateLoadClass(className, searchDynamic, visited);
    }

    /**
     * Loads a class as {@link #delegateLoadClass(String, boolean)} does, with the class loaders
     * that the current search visited. {@link #delegateLoadClass(String, boolean)} calls this
     * method with an empty set at the start of a search. Each delegation to a different class
     * loader calls this method of that class loader with the same set. A class loader that is in
     * the visited set gives no class. The method adds this class loader to the set, and does not
     * search a required bundle whose class loader is in the set.
     *
     * <p>A different class loader that delegates a load to this class loader calls this method, not
     * {@link #delegateLoadClass(String, boolean)}. A subclass that changes the delegated loads must
     * override this method.
     *
     * @param className the name of the class
     * @param searchDynamic {@code true} to search the dynamic imports
     * @param visited the class loaders that the current search visited
     * @return the class
     * @throws ClassNotFoundException if the method cannot find the class, or if this class loader
     *     is in the visited set
     */
    protected Class<?> delegateLoadClass(
            String className, boolean searchDynamic, Set<BundleClassLoader> visited)
            throws ClassNotFoundException {
        if (DETECTED.get() != null) {
            return searchClass(className, searchDynamic, visited);
        }

        List<BundleClassLoader> detected = new ArrayList<>();
        DETECTED.set(detected);
        try {
            return searchClass(className, searchDynamic, visited);
        } finally {
            DETECTED.remove();
            activateDetected(detected);
        }
    }

    private static Set<BundleClassLoader> newVisited() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    /**
     * Searches the sources of {@link #delegateLoadClass(String, boolean)} for a class. The method
     * holds no lock while it delegates the load to a different class loader. It holds the class
     * loading lock of the class name while it defines the class from the bound class path, and the
     * lock of the dynamic imports while it gets a wire for a dynamic import.
     *
     * @param className the name of the class
     * @param searchDynamic {@code true} to search the dynamic imports
     * @param visited the class loaders that the current search visited
     * @return the class
     * @throws ClassNotFoundException if the method cannot find the class, or if this class loader
     *     is in the visited set
     */
    @SuppressWarnings({"EmptyCatchBlock"})
    private Class<?> searchClass(
            String className, boolean searchDynamic, Set<BundleClassLoader> visited)
            throws ClassNotFoundException {
        if (!visited.add(this)) {
            throw new ClassNotFoundException(className);
        }

        Class<?> clazz = findDefinedAndDetect(className);
        if (clazz != null) {
            return clazz;
        }

        String packageName = className.substring(0, Math.max(0, className.lastIndexOf('.')));

        String wireCheck = className.replace('.', '/');
        Wire importWire = findWire(wires, packageName);
        if (importWire != null) {
            if (!importWire.validFor(wireCheck)) {
                throw new ClassNotFoundException(className);
            }

            BundleClassLoader exporter = importWire.getBundleClassLoader();

            return exporter.delegateLoadClass(className, searchDynamic, visited);
        }

        for (Wire wire : requiredBundles) {
            BundleClassLoader required = wire.getBundleClassLoader();
            if (visited.contains(required) || !wire.validFor(wireCheck)) {
                continue;
            }

            try {
                return required.delegateLoadClass(className, searchDynamic, visited);
            } catch (ClassNotFoundException doNothing) {
                // The required bundle does not provide the class.
            }
        }

        synchronized (getClassLoadingLock(className)) {
            Class<?> loaded = findDefinedAndDetect(className);
            if (loaded != null) {
                return loaded;
            }

            for (ResourceLocation location : boundClassPath) {
                try {
                    return findClass(location, className);
                } catch (ClassNotFoundException doNothing) {
                    // This bundle class path location does not contain the class.
                }
            }
        }

        if (stopsBeforeDynamicImports(packageName)) {
            throw new ClassNotFoundException("Package " + packageName + " for " + className);
        }

        if (!searchDynamic) {
            throw new ClassNotFoundException();
        }

        Wire dynamicWire = resolveDynamicWire(packageName);
        if (dynamicWire == null || !dynamicWire.validFor(wireCheck)) {
            throw new ClassNotFoundException();
        }

        BundleClassLoader exporter = dynamicWire.getBundleClassLoader();

        return exporter.delegateLoadClass(className, true, visited);
    }

    /**
     * Returns whether this class loader has a fixed source for a package.
     *
     * @param packageName the name of the package
     * @return {@code true} if this class loader has an import wire for the package, if the bundle
     *     exports the package, or if a required bundle gives the package
     */
    private boolean isWired(String packageName) {
        return findWire(wires, packageName) != null || stopsBeforeDynamicImports(packageName);
    }

    /**
     * Returns whether the search for a package stops before the dynamic imports. The search stops
     * if the bundle exports the package or if a required bundle gives the package.
     *
     * @param packageName the name of the package
     * @return {@code true} if the dynamic imports do not apply to the package
     */
    private boolean stopsBeforeDynamicImports(String packageName) {
        for (String exportedPackage : exportedPackages) {
            if (exportedPackage.equals(packageName)) {
                return true;
            }
        }

        return findWire(requiredBundles, packageName) != null;
    }

    /**
     * Returns whether a package pattern of a dynamic import matches a package. The empty pattern
     * matches each package. A pattern that ends with {@code .} matches each package whose name
     * starts with the pattern.
     *
     * @param packagePattern the package pattern of a dynamic import
     * @param packageName the name of the package
     * @return {@code true} if the pattern matches the package
     */
    private static boolean matchesPattern(String packagePattern, String packageName) {
        return packagePattern.length() == 0
                || (packagePattern.endsWith(".") && packageName.startsWith(packagePattern))
                || packageName.equals(packagePattern);
    }

    /**
     * Returns a class that this class loader defined before. If the class is a trigger of the lazy
     * activation, the method adds this class loader to the detected class loaders of the current
     * thread.
     *
     * <p>{@link #findLoadedClass(String)} also returns a class that a different class loader
     * defined, if the JVM asked this class loader for the class. This method does not return such a
     * class.
     *
     * @param className the name of the class
     * @return the class, or {@code null} if this class loader did not define the class
     */
    private Class<?> findDefinedAndDetect(String className) {
        Class<?> loaded = findLoadedClass(className);
        if (loaded == null || loaded.getClassLoader() != this) {
            return null;
        }

        if (isActivationTrigger(className)) {
            DETECTED.get().add(this);
        }

        return loaded;
    }

    /**
     * Returns the wire of a dynamic import for a package. If this class loader already has a wire
     * for the package, the method returns that wire. Otherwise the method asks the bundle manager
     * for a wire of the first dynamic import that matches the package, and adds that wire to the
     * wires of this class loader. Only one thread at a time runs this method for a class loader.
     * The caller applies the filters of the wire.
     *
     * @param packageName the name of the package
     * @return the wire, or {@code null} if no dynamic import gives a wire
     */
    private Wire resolveDynamicWire(String packageName) {
        synchronized (dynamicImports) {
            Wire existing = findWire(wires, packageName);
            if (existing != null) {
                return existing;
            }

            for (DynamicDescription dynamicDescription : dynamicImports) {
                for (String packagePattern : dynamicDescription.getPackagePatterns()) {
                    if (matchesPattern(packagePattern, packageName)) {
                        BundleController bundleController = bundleGeneration.getBundleController();
                        ImportDescription importDescription =
                                new ImportDescription(
                                        Collections.singleton(packageName),
                                        dynamicDescription.getParameters(),
                                        dynamicDescription.getDeclaredAttributes());

                        Wire wire =
                                bundleController
                                        .getFramework()
                                        .getBundleManager()
                                        .resolve(bundleController, importDescription);

                        if (wire != null) {
                            // todo: should we remove this description if a wire is created?
                            wires.add(wire);

                            return wire;
                        }
                    }
                }
            }
        }

        return null;
    }

    /**
     * Finds the bundle generation that a dynamic import of this bundle gives for a package. The
     * method adds no wire and resolves no bundle.
     *
     * @param packageName the name of the package
     * @return the bundle generation that exports the package, or {@code null} if this class loader
     *     has a wire for the package, if this bundle exports the package, if a required bundle
     *     gives the package, or if no dynamic import gives a wire for the package
     */
    BundleGeneration findDynamicSource(String packageName) {
        if (isWired(packageName)) {
            return null;
        }

        BundleController bundleController = bundleGeneration.getBundleController();
        BundleManager bundleManager = framework.getBundleManager();

        for (DynamicDescription dynamicDescription : dynamicImports) {
            for (String packagePattern : dynamicDescription.getPackagePatterns()) {
                if (matchesPattern(packagePattern, packageName)) {
                    ImportDescription importDescription =
                            new ImportDescription(
                                    Collections.singleton(packageName),
                                    dynamicDescription.getParameters(),
                                    dynamicDescription.getDeclaredAttributes());
                    Wire wire = bundleManager.findDynamicWire(bundleController, importDescription);

                    if (wire != null) {
                        return wire.getBundleGeneration();
                    }
                }
            }
        }

        return null;
    }

    private Class<?> findClass(final ResourceLocation location, final String className)
            throws ClassNotFoundException {
        ClassDefinition definition;
        try {
            definition =
                    AccessController.doPrivileged(
                            (PrivilegedExceptionAction<ClassDefinition>)
                                    () -> readClass(location, className),
                            bundleGeneration.getBundleController().getFramework().getAcc());
        } catch (PrivilegedActionException e) {
            throw (ClassNotFoundException) e.getException();
        }

        // The JVM loads the superclass and the interfaces during defineClass, on the current stack.
        definePackage(className, definition.codeSourceUrl, definition.manifest);

        List<BundleClassLoader> detected = DETECTED.get();
        int position = detected.size();
        boolean trigger = isActivationTrigger(className);
        if (trigger) {
            detected.add(this);
        }

        byte[] bytes = definition.bytes;
        boolean defined = false;
        try {
            Class<?> result =
                    defineClass(className, bytes, 0, bytes.length, definition.protectionDomain);
            defined = true;

            return result;
        } finally {
            if (trigger && !defined) {
                detected.remove(position);
            }
        }
    }

    /**
     * Returns whether a class of this bundle starts the lazy activation of the bundle. The bundle
     * must wait for lazy activation, and the package of the class must be a trigger of the
     * activation policy.
     *
     * @param className the name of the class
     * @return {@code true} if a load of the class starts the lazy activation
     */
    private boolean isActivationTrigger(String className) {
        if (!isLazyActivation()) {
            return false;
        }

        String packageName = className.substring(0, Math.max(0, className.lastIndexOf('.')));
        LazyActivationDescription description =
                bundleGeneration.getArchiveStore().getLazyActivationDescription();

        return description.isTrigger(packageName);
    }

    /**
     * Reads a class file of this bundle and assigns the protection domain of the class. The caller
     * runs this method in a privileged region.
     *
     * @param location the class path location that holds the class file
     * @param className the name of the class
     * @return the values that define the class
     * @throws ClassNotFoundException if the location has no class file for the class, or if the
     *     method cannot read it
     */
    private ClassDefinition readClass(ResourceLocation location, String className)
            throws ClassNotFoundException {
        BundleManager manager = framework.getBundleManager();

        // first think check if we are allowed to define the package
        SecurityManager securityManager = System.getSecurityManager();
        if (securityManager != null) {
            int packageEnd = className.lastIndexOf('.');
            if (packageEnd >= 0) {
                String packageName = className.substring(0, packageEnd);
                securityManager.checkPackageDefinition(packageName);
            }
        }

        // convert the class name to a file name
        String resourceName = className.replace('.', '/') + ".class";

        // find the class file resource
        ResourceHandle resourceHandle = location.getResourceHandle(resourceName);

        if (resourceHandle == null) {
            throw new ClassNotFoundException(className);
        }

        byte[] bytes;
        Manifest manifest;
        try {
            // get the bytes from the class file
            bytes = resourceHandle.getBytes();

            // get the manifest for defining the packages
            manifest = resourceHandle.getManifest();
        } catch (IOException e) {
            throw new ClassNotFoundException(className, e);
        }

        // get the certificates for the code source
        Certificate[] certificates = resourceHandle.getCertificates();

        // the code source url is used to define the package and as the
        // security context for the class
        URL codeSourceUrl = resourceHandle.getCodeSourceUrl();

        // this is the security context of the class
        CodeSource codeSource = new CodeSource(codeSourceUrl, certificates);

        PermissionCollection permissions = getPermissions(location, codeSource);
        ProtectionDomain protectionDomain =
                manager.getProtectionDomainFactory()
                        .assignProtectionDomain(bundleGeneration, codeSource, permissions);

        return new ClassDefinition(bytes, manifest, codeSourceUrl, protectionDomain);
    }

    /** The values that define a class of this bundle. */
    private static final class ClassDefinition {
        private final byte[] bytes;
        private final Manifest manifest;
        private final URL codeSourceUrl;
        private final ProtectionDomain protectionDomain;

        ClassDefinition(
                byte[] bytes, Manifest manifest, URL codeSourceUrl, ProtectionDomain domain) {
            this.bytes = bytes;
            this.manifest = manifest;
            this.codeSourceUrl = codeSourceUrl;
            this.protectionDomain = domain;
        }
    }

    /**
     * Activates the bundles of class loaders in the reverse order of detection. If a class loader
     * is in the list more than one time, its first position applies.
     *
     * @param detected the class loaders in the order of detection
     */
    private static void activateDetected(List<BundleClassLoader> detected) {
        List<BundleClassLoader> classLoaders = new ArrayList<>(new LinkedHashSet<>(detected));
        Collections.reverse(classLoaders);

        for (BundleClassLoader classLoader : classLoaders) {
            classLoader.activateLazily();
        }
    }

    /**
     * Activates the bundle of this class loader, if the bundle waits for lazy activation. A failure
     * of the activation gives a framework {@code ERROR} event, and the class load succeeds. While
     * the framework stops its bundles, this method does not activate the bundle. While a different
     * call activates the bundle, this method returns immediately.
     */
    private void activateLazily() {
        if (!isLazyActivation() || framework.isShuttingDown()) {
            return;
        }

        if (!activating.compareAndSet(false, true)) {
            return;
        }

        BundleManager manager = framework.getBundleManager();
        try {
            manager.performActivation(bundleGeneration);
        } catch (BundleException be) {
            BundleController bundleController = bundleGeneration.getBundleController();
            manager.fireFrameworkEvent(
                    new FrameworkEvent(FrameworkEvent.ERROR, bundleController, be));
        } finally {
            activating.set(false);
        }
    }

    private synchronized void definePackage(String className, URL jarUrl, Manifest manifest) {
        int packageEnd = className.lastIndexOf('.');
        if (packageEnd < 0) {
            return;
        }

        String packageName = className.substring(0, packageEnd);
        String packagePath = packageName.replace('.', '/') + "/";

        Attributes packageAttributes = null;
        Attributes mainAttributes = null;
        if (manifest != null) {
            packageAttributes = manifest.getAttributes(packagePath);
            mainAttributes = manifest.getMainAttributes();
        }
        Package pkg = definedPackages.get(packageName);
        if (pkg != null) {
            if (pkg.isSealed()) {
                if (!pkg.isSealed(jarUrl)) {
                    throw new SecurityException(
                            "Package was already sealed with another URL: package="
                                    + packageName
                                    + ", url="
                                    + jarUrl);
                }
            } else {
                if (isSealed(packageAttributes, mainAttributes)) {
                    throw new SecurityException(
                            "Package was already been loaded and not sealed: package="
                                    + packageName
                                    + ", url="
                                    + jarUrl);
                }
            }
        } else {
            String specTitle =
                    getAttribute(
                            Attributes.Name.SPECIFICATION_TITLE, packageAttributes, mainAttributes);
            String specVendor =
                    getAttribute(
                            Attributes.Name.SPECIFICATION_VENDOR,
                            packageAttributes,
                            mainAttributes);
            String specVersion =
                    getAttribute(
                            Attributes.Name.SPECIFICATION_VERSION,
                            packageAttributes,
                            mainAttributes);
            String implTitle =
                    getAttribute(
                            Attributes.Name.IMPLEMENTATION_TITLE,
                            packageAttributes,
                            mainAttributes);
            String implVendor =
                    getAttribute(
                            Attributes.Name.IMPLEMENTATION_VENDOR,
                            packageAttributes,
                            mainAttributes);
            String implVersion =
                    getAttribute(
                            Attributes.Name.IMPLEMENTATION_VERSION,
                            packageAttributes,
                            mainAttributes);

            URL sealBase = null;
            if (isSealed(packageAttributes, mainAttributes)) {
                sealBase = jarUrl;
            }

            try {
                Package defined =
                        definePackage(
                                packageName,
                                specTitle,
                                specVersion,
                                specVendor,
                                implTitle,
                                implVersion,
                                implVendor,
                                sealBase);
                definedPackages.put(packageName, defined);
            } catch (IllegalArgumentException iae) {
                // Java 8 refuses a package that an ancestor class loader defined. The class
                // still loads in this class loader.
            }
        }
    }

    /**
     * Sets the class path locations that come from the archives of the attached fragments. A class
     * from such a location gets the permissions of its fragment, not of the host.
     *
     * @param fragmentLocations the fragment of each class path location of a fragment archive. The
     *     method keeps a copy that compares the locations by identity.
     */
    void setFragmentLocations(Map<ResourceLocation, FragmentGeneration> fragmentLocations) {
        Map<ResourceLocation, FragmentGeneration> copy = new IdentityHashMap<>(fragmentLocations);
        this.fragmentLocations = Collections.unmodifiableMap(copy);
    }

    /**
     * Returns the permissions of a class from a class path location. A location of a fragment
     * archive gives the permissions of the fragment generation and the local permissions of the
     * fragment archive. Each other location gives {@link #getPermissions(CodeSource)}.
     */
    private PermissionCollection getPermissions(ResourceLocation location, CodeSource codeSource) {
        FragmentGeneration fragment = fragmentLocations.get(location);
        if (fragment == null) {
            return getPermissions(codeSource);
        }

        PermissionCollection implied = super.getPermissions(codeSource);
        List<PermissionInfo> local =
                fragmentLocalPermissions.computeIfAbsent(fragment, this::readLocalPermissions);

        return new BundlePermissionCollection(
                fragment, implied, local == NO_LOCAL_PERMISSIONS ? null : local, this);
    }

    private List<PermissionInfo> readLocalPermissions(FragmentGeneration fragment) {
        List<PermissionInfo> result = LocalPermissions.read(fragment.getArchiveStore());

        return result == null ? NO_LOCAL_PERMISSIONS : result;
    }

    @Override
    protected PermissionCollection getPermissions(CodeSource codesource) {
        PermissionCollection implied = super.getPermissions(codesource);
        List<PermissionInfo> local = getLocalPermissions();

        return new BundlePermissionCollection(bundleGeneration, implied, local, this);
    }

    /**
     * Returns the local permissions of the bundle. The bundle sets them in the permission resource
     * {@code OSGI-INF/permissions.perm} of its archive. The method ignores comment lines, empty
     * lines and lines that are not a valid encoded permission info.
     *
     * @return the local permissions, or {@code null} if the archive has no permission resource
     */
    private List<PermissionInfo> getLocalPermissions() {
        List<PermissionInfo> result = localPermissions;
        if (result != null) {
            return result == NO_LOCAL_PERMISSIONS ? null : result;
        }

        result = LocalPermissions.read(bundleGeneration.getArchiveStore());
        localPermissions = result == null ? NO_LOCAL_PERMISSIONS : result;

        return result;
    }

    private String getAttribute(
            Attributes.Name name, Attributes packageAttributes, Attributes mainAttributes) {
        if (packageAttributes != null) {
            String value = packageAttributes.getValue(name);
            if (value != null) {
                return value;
            }
        }
        if (mainAttributes != null) {
            return mainAttributes.getValue(name);
        }
        return null;
    }

    private boolean isSealed(Attributes packageAttributes, Attributes mainAttributes) {
        return "true"
                .equalsIgnoreCase(
                        getAttribute(Attributes.Name.SEALED, packageAttributes, mainAttributes));
    }
}
