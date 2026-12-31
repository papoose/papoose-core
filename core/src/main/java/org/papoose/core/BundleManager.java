// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.apache.xbean.classloader.ResourceLocation;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.BundleException;
import org.osgi.framework.BundleListener;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.FrameworkListener;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServicePermission;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.Version;
import org.osgi.framework.hooks.service.EventHook;
import org.osgi.framework.hooks.service.FindHook;
import org.osgi.framework.hooks.service.ListenerHook;
import org.papoose.core.descriptions.DynamicDescription;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.descriptions.ImportDescription;
import org.papoose.core.descriptions.LazyActivationDescription;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.spi.BundleStore;
import org.papoose.core.spi.LocationMapper;
import org.papoose.core.spi.ProtectionDomainFactory;
import org.papoose.core.spi.Solution;
import org.papoose.core.spi.Store;
import org.papoose.core.util.BundleUtils;
import org.papoose.core.util.ResolverUtils;
import org.papoose.core.util.SecurityUtils;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.security.AccessController;
import java.security.PrivilegedAction;
import java.security.PrivilegedExceptionAction;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Dictionary;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Manages the installed bundles of a framework instance. The bundle manager installs, resolves,
 * starts, stops and uninstalls bundles. It also delivers bundle, framework and service events to
 * the listeners of the installed bundles.
 */
public class BundleManager {
    private static final String CLASS_NAME = BundleManager.class.getName();
    private static final int NO_RESTART = -1;
    private final Logger logger = Logger.getLogger(CLASS_NAME);
    private final ReadWriteLock readWriteLock = new ReentrantReadWriteLock();
    private final Map<String, BundleController> locations = new HashMap<>();
    private final Map<NameVersionKey, Generation> nameVersions = new HashMap<>();
    private final Map<Long, BundleController> installedBundles =
            Collections.synchronizedMap(
                    new HashMap<>()); // todo: handy but not sure it's consistently maintained
    private final Papoose framework;
    private final Store store;
    private volatile ProtectionDomainFactory protectionDomainFactory;
    private volatile Consumer<Generation> permissionAssigner = generation -> {};
    private final AtomicLong bundleCounter = new AtomicLong(0);

    /** The wires that use an export of a fragment, mapped to the host that the wire goes to. */
    private final Map<Wire, BundleGeneration> fragmentExportWires =
            Collections.synchronizedMap(new IdentityHashMap<>());

    /**
     * Creates a bundle manager with a {@link DefaultProtectionDomainFactory}.
     *
     * @param framework the framework instance
     * @param store the store of the bundle stores and the archive stores
     */
    public BundleManager(Papoose framework, Store store) {
        this.framework = framework;
        this.store = store;
        this.protectionDomainFactory = new DefaultProtectionDomainFactory();
    }

    /**
     * Returns the store of this bundle manager.
     *
     * @return the store
     */
    public Store getStore() {
        return store;
    }

    void setProtectionDomainFactory(ProtectionDomainFactory protectionDomainFactory) {
        this.protectionDomainFactory = protectionDomainFactory;
    }

    ProtectionDomainFactory getProtectionDomainFactory() {
        return protectionDomainFactory;
    }

    /**
     * Sets the action that gives a new generation its protection domain. The bundle manager calls
     * the action for each generation of an installed, loaded or updated bundle, before other code
     * can get the generation. The calling thread can hold the write lock of this bundle manager.
     */
    void setPermissionAssigner(Consumer<Generation> permissionAssigner) {
        this.permissionAssigner = permissionAssigner;
    }

    /**
     * Opens an input stream on the code source of a generation of an installed bundle.
     *
     * @param bundleId the id of the bundle
     * @param generationId the generation number
     * @return the input stream from the archive store of the generation
     * @throws IOException if no installed bundle has the id, if the bundle has no generation with
     *     the generation id, or if the archive store cannot open the stream. The method also throws
     *     this exception if an interrupt stops the wait for the read lock.
     */
    public InputStream getInputStreamForCodesource(long bundleId, int generationId)
            throws IOException {
        try {
            readLock();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("Request for stream interrupted", ie);
        }

        BundleController bundle;
        try {
            if (!installedBundles.containsKey(bundleId)) {
                throw new IOException("Unable to find bundle " + bundleId);
            }

            bundle = installedBundles.get(bundleId);
        } finally {
            readUnlock();
        }

        Generation generation = (bundle != null ? bundle.getGenerations().get(generationId) : null);
        if (generation != null) {
            return generation.getArchiveStore().getInputStreamForCodeSource();
        }

        throw new IOException(
                "Unable to find archive store generation "
                        + generationId
                        + " for bundle "
                        + bundleId);
    }

    /**
     * Opens an input stream on an entry of a generation of an installed bundle.
     *
     * @param bundleId the id of the bundle
     * @param generationId the generation number
     * @param path the path of the entry
     * @return the input stream from the archive store of the generation
     * @throws IOException if no installed bundle has the id, if the bundle has no generation with
     *     the generation id, or if the archive store cannot open the stream. The method also throws
     *     this exception if an interrupt stops the wait for the read lock.
     */
    public InputStream getInputStreamForEntry(long bundleId, int generationId, String path)
            throws IOException {
        try {
            readLock();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("Request for stream interrupted", ie);
        }

        BundleController bundle;
        try {
            if (!installedBundles.containsKey(bundleId)) {
                throw new IOException("Unable to find bundle " + bundleId);
            }

            bundle = installedBundles.get(bundleId);
        } finally {
            readUnlock();
        }

        Generation generation = (bundle != null ? bundle.getGenerations().get(generationId) : null);
        if (generation != null) {
            return generation.getArchiveStore().getInputStreamForEntry(path);
        }

        throw new IOException(
                "Unable to find archive store generation "
                        + generationId
                        + " for bundle "
                        + bundleId);
    }

    /**
     * Opens an input stream on a resource of a generation of an installed bundle.
     *
     * @param bundleId the id of the bundle
     * @param generationId the generation number
     * @param location the resource location that the archive store uses
     * @param path the path of the resource
     * @return the input stream from the archive store of the generation
     * @throws IOException if no installed bundle has the id, if the bundle has no generation with
     *     the generation id, or if the archive store cannot open the stream. The method also throws
     *     this exception if an interrupt stops the wait for the read lock.
     */
    public InputStream getInputStreamForResource(
            long bundleId, int generationId, int location, String path) throws IOException {
        try {
            readLock();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("Request for stream interrupted", ie);
        }

        BundleController bundle;
        try {
            if (!installedBundles.containsKey(bundleId)) {
                throw new IOException("Unable to find bundle " + bundleId);
            }

            bundle = installedBundles.get(bundleId);
        } finally {
            readUnlock();
        }

        Generation generation = (bundle != null ? bundle.getGenerations().get(generationId) : null);
        if (generation != null) {
            return generation.getArchiveStore().getInputStreamForResource(location, path);
        }

        throw new IOException(
                "Unable to find archive store generation "
                        + generationId
                        + " for bundle "
                        + bundleId);
    }

    /**
     * Returns the installed bundle with the given id.
     *
     * @param bundleId the id of the bundle
     * @return the bundle, or {@code null} if no installed bundle has the id
     */
    public BundleController getBundle(long bundleId) {
        return installedBundles.get(bundleId);
    }

    /**
     * Returns whether this framework instance created a bundle. The {@code Framework} object of
     * this framework instance is not a {@link BundleController}. The bundle context of that object
     * is the context of the system bundle.
     *
     * @param bundle the bundle, or {@code null}
     * @return {@code true} if this framework instance created the bundle. An uninstalled bundle
     *     also gives {@code true}.
     */
    public boolean isOwnBundle(Bundle bundle) {
        if (bundle == null) {
            return false;
        }

        if (bundle instanceof BundleController) {
            return ((BundleController) bundle).getFramework() == framework;
        }

        PrivilegedAction<BundleContext> action = bundle::getBundleContext;
        BundleContext context = AccessController.doPrivileged(action);

        return context != null && context.getBundle() == getBundle(0);
    }

    /**
     * Returns the installed bundles.
     *
     * @return a new array of the installed bundles
     */
    public BundleController[] getBundles() {
        Collection<BundleController> bundles = installedBundles.values();
        return bundles.toArray(new BundleController[bundles.size()]);
    }

    /**
     * Installs the system bundle. The system bundle gets the id 0 and the bundle store that {@link
     * Store#obtainSystemBundleStore()} returns. If the installation fails, the method removes the
     * bundle store with the id 0.
     *
     * @param version the version of the system bundle
     * @return the system bundle
     * @throws BundleException if the manager already has a system bundle, if a bundle with the same
     *     symbolic name and version exists, or if the installation fails. The method also throws
     *     this exception if an interrupt stops the wait for the write lock.
     * @throws FatalError if the method cannot remove the bundle store after a failure
     */
    public Bundle installSystemBundle(Version version) throws BundleException {
        try {
            writeLock();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new BundleException("Request for stream interrupted", ie);
        }

        try {
            if (locations.containsKey(Constants.SYSTEM_BUNDLE_LOCATION)) {
                throw new BundleException("System bundle already installed");
            }

            final long systemBundleId = 0;
            try {
                BundleStore bundleStore = store.obtainSystemBundleStore();

                BundleController systemBundle =
                        new SystemBundleController(framework, bundleStore, version);

                NameVersionKey key = new NameVersionKey(systemBundle.getSymbolicName(), version);
                if (nameVersions.containsKey(key)) {
                    throw new BundleException(
                            "Bundle already registered with name "
                                    + key.getSymbolicName()
                                    + " and version "
                                    + key.getVersion());
                }

                BundleUtils.insertSystemClassLoader(
                        framework, (BundleGeneration) systemBundle.getCurrentGeneration());

                nameVersions.put(key, systemBundle.getCurrentGeneration());
                locations.put(Constants.SYSTEM_BUNDLE_LOCATION, systemBundle);
                installedBundles.put(systemBundleId, systemBundle);

                framework.getResolver().added(systemBundle.getCurrentGeneration());

                bundleStore.markModified();

                return systemBundle;
            } catch (BundleException be) {
                try {
                    store.removeBundleStore(systemBundleId);
                } catch (BundleException e) {
                    throw new FatalError(
                            "Unable to remove bundle at location "
                                    + Constants.SYSTEM_BUNDLE_LOCATION,
                            e);
                }
                throw be;
            } catch (RuntimeException e) {
                try {
                    store.removeBundleStore(systemBundleId);
                } catch (BundleException be) {
                    throw new FatalError(
                            "Unable to remove bundle at location "
                                    + Constants.SYSTEM_BUNDLE_LOCATION,
                            be);
                }
                throw new BundleException(
                        "Error occurred while loading location " + Constants.SYSTEM_BUNDLE_LOCATION,
                        e);
            }
        } finally {
            writeUnlock();
        }
    }

    /**
     * Installs a bundle from an input stream. If a bundle with the same location exists, the method
     * returns that bundle and does not read the stream. Otherwise, the method gives the bundle a
     * new id and sets its state to {@code INSTALLED}. Then the method fires an {@code INSTALLED}
     * bundle event. If the installation fails, the method removes the bundle store of the new id.
     *
     * <p>The caller must have {@link AdminPermission#LIFECYCLE} for the bundle. For an extension
     * bundle, the caller must also have {@link AdminPermission#EXTENSIONLIFECYCLE}.
     *
     * @param location the location of the bundle
     * @param inputStream the input stream of the bundle archive
     * @return the installed bundle
     * @throws BundleException if a bundle with the same symbolic name and version exists, or if the
     *     installation fails. The method also throws this exception if an interrupt stops the wait
     *     for the write lock.
     * @throws SecurityException if the caller does not have the necessary {@link AdminPermission}
     * @throws FatalError if the method cannot remove the bundle store after a failure
     */
    public Bundle installBundle(String location, InputStream inputStream) throws BundleException {
        try {
            writeLock();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new BundleException("Request for stream interrupted", ie);
        }

        BundleController bundle;

        try {
            if (locations.containsKey(location)) {
                return locations.get(location);
            }

            long bundleId = bundleCounter.incrementAndGet();

            try {
                BundleStore bundleStore =
                        privileged(() -> store.allocateBundleStore(bundleId, location));

                ArchiveStore archiveStore =
                        privileged(
                                () -> store.allocateArchiveStore(framework, bundleId, inputStream));

                NameVersionKey key = obtainNameVersionKey(archiveStore);

                BundleUtils.confirmRequiredExecutionEnvironment(
                        framework, archiveStore.getBundleRequiredExecutionEnvironment());

                bundle = new BundleController(framework, bundleStore);

                Generation generation = allocateGeneration(bundle, archiveStore);

                bundle.getGenerations().put(archiveStore.getGeneration(), generation);
                bundle.setCurrentGeneration(generation);

                SecurityUtils.checkAdminPermission(bundle, AdminPermission.LIFECYCLE);
                if (generation instanceof ExtensionGeneration) {
                    SecurityUtils.checkAdminPermission(bundle, AdminPermission.EXTENSIONLIFECYCLE);
                }

                BundleUtils.confirmBootClasspathSupport(framework, generation);

                if (key != null) {
                    nameVersions.put(key, generation);
                }
                locations.put(location, bundle);
                installedBundles.put(bundleId, bundle);

                framework.getResolver().added(generation);

                bundleStore.markModified();

                generation.setState(Bundle.INSTALLED);

            } catch (BundleException be) {
                try {
                    removeBundleStore(bundleId);
                } catch (BundleException e) {
                    throw new FatalError("Unable to remove bundle at location " + location, e);
                }
                throw be;
            } catch (SecurityException se) {
                try {
                    removeBundleStore(bundleId);
                } catch (BundleException be) {
                    throw new FatalError("Unable to remove bundle at location " + location, be);
                }
                throw se;
            } catch (RuntimeException e) {
                try {
                    removeBundleStore(bundleId);
                } catch (BundleException be) {
                    throw new FatalError("Unable to remove bundle at location " + location, be);
                }
                throw new BundleException("Error occurred while loading location " + location, e);
            }
        } finally {
            writeUnlock();
        }

        fireBundleEvent(new BundleEvent(BundleEvent.INSTALLED, bundle));

        return bundle;
    }

    /**
     * Creates a generation and gives it its protection domain. The method calls the permission
     * assigner with the permissions of the framework, not of the caller.
     */
    private Generation allocateGeneration(BundleController bundle, ArchiveStore archiveStore)
            throws BundleException {
        Generation generation = BundleUtils.allocateGeneration(framework, bundle, archiveStore);

        privileged(
                () -> {
                    permissionAssigner.accept(generation);
                    return null;
                });

        return generation;
    }

    /**
     * Removes the bundle store of a bundle. The method does the file operations with the
     * permissions of the framework, not of the caller.
     *
     * @param bundleId the id of the bundle
     * @throws BundleException if the store cannot remove the bundle store
     */
    private void removeBundleStore(long bundleId) throws BundleException {
        privileged(
                () -> {
                    store.removeBundleStore(bundleId);
                    return null;
                });
    }

    /**
     * Runs a store operation or the creation of a class loader with the permissions of the
     * framework, not of the caller.
     *
     * @param <T> the result type of the operation
     * @param action the operation
     * @return the result of the operation
     * @throws BundleException if the operation throws a {@code BundleException}, or a checked
     *     exception that the method gives as the cause
     */
    private <T> T privileged(PrivilegedExceptionAction<T> action) throws BundleException {
        try {
            return SecurityUtils.doPrivilegedExceptionAction(action, framework.getAcc());
        } catch (BundleException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new BundleException("Store operation failed", e);
        }
    }

    /**
     * Returns the key of the symbolic name and the version of an archive store.
     *
     * @param archiveStore the archive store
     * @return the key, or {@code null} if the archive store has no symbolic name
     * @throws BundleException if an installed bundle has the same symbolic name and version
     */
    private NameVersionKey obtainNameVersionKey(ArchiveStore archiveStore) throws BundleException {
        String symbolicName = archiveStore.getBundleSymbolicName();
        if (symbolicName == null) {
            return null;
        }

        NameVersionKey key = new NameVersionKey(symbolicName, archiveStore.getBundleVersion());
        if (nameVersions.containsKey(key)) {
            throw new BundleException(
                    "Bundle already registered with name "
                            + key.getSymbolicName()
                            + " and version "
                            + key.getVersion());
        }

        return key;
    }

    /**
     * Resolves an installed bundle. For each generation in the solutions of the resolver, the
     * method creates a class loader and sets the state to {@code RESOLVED}. Then the method
     * attaches the fragments of the solution to the generation, in ascending bundle id order. Each
     * attached fragment in the {@code INSTALLED} state goes to the {@code RESOLVED} state and gets
     * a {@code RESOLVED} bundle event. Then the method fires a {@code RESOLVED} bundle event for
     * the generation. Last, the method fires one {@code INFO} framework event for each entry of the
     * Bundle-ClassPath header of the generation or of an attached fragment that the method cannot
     * find. The source of the event is the bundle of the header.
     *
     * @param target the bundle to resolve
     * @return {@code true} if the resolution succeeds. {@code false} if the state of the bundle is
     *     not {@code INSTALLED}, if the resolver finds no solution, or if the resolution throws a
     *     {@link BundleException}.
     */
    public boolean resolve(Bundle target) {
        if (target.getState() != Bundle.INSTALLED) {
            return false;
        }

        try {
            return resolveInstalled((BundleController) target);
        } catch (BundleException be) {
            logger.log(Level.WARNING, "Unable to resolve bundle", be);
            return false;
        }
    }

    private boolean resolveInstalled(BundleController bundleController) throws BundleException {
        Generation generation = bundleController.getCurrentGeneration();
        Set<Solution> solutions = framework.getResolver().resolve(generation);

        if (solutions.isEmpty()) {
            return false;
        }

        for (Solution solution : solutions) {
            finishResolution(solution);
        }
        return true;
    }

    /**
     * Resolves a dynamic import of a bundle. The method finishes the resolution of each other
     * bundle in the solutions of the resolver. The method adds one to the reference count of the
     * export of the wire that it returns. The caller adds the wire to the wires of the class loader
     * of the bundle.
     *
     * @param target the bundle that imports the package
     * @param importDescription the import description of the package
     * @return the wire for the import, or {@code null} if the resolver finds no solution or throws
     *     a {@link BundleException}
     */
    public Wire resolve(Bundle target, ImportDescription importDescription) {
        assert target != null;
        assert importDescription != null;

        Wire result = null;

        try {
            BundleController targetController = (BundleController) target;
            BundleGeneration targetGeneration =
                    (BundleGeneration) targetController.getCurrentGeneration();
            Set<Solution> solutions =
                    framework.getResolver().resolve(targetGeneration, importDescription);

            if (solutions.isEmpty()) {
                return null;
            }

            for (Solution solution : solutions) {
                BundleGeneration solutionGeneration = solution.getBundle();

                if (solutionGeneration == targetGeneration) {
                    result = solution.getWires().iterator().next();
                    result.getExportDescription().incrementReferenceCount();
                    recordFragmentExportWire(result);
                } else {
                    finishResolution(solution);
                }
            }

            assert result != null;
        } catch (BundleException be) {
            logger.log(Level.FINEST, "Unable to resolve bundle's dynamic import", be);
        }

        return result;
    }

    /**
     * Finds the wire that the resolver gives for a dynamic import of a bundle. The method does not
     * finish the resolution of a bundle and adds no wire.
     *
     * @param target the bundle that imports the package
     * @param importDescription the import description of the package
     * @return the wire for the import, or {@code null} if the resolver gives no wire. The resolver
     *     gives no wire for a bundle that is not resolved or that is uninstalled.
     */
    public Wire findDynamicWire(Bundle target, ImportDescription importDescription) {
        BundleController targetController = (BundleController) target;
        BundleGeneration targetGeneration =
                (BundleGeneration) targetController.getCurrentGeneration();

        try {
            Set<Solution> solutions =
                    framework.getResolver().resolve(targetGeneration, importDescription);

            for (Solution solution : solutions) {
                if (solution.getBundle() == targetGeneration) {
                    return solution.getWires().iterator().next();
                }
            }
        } catch (BundleException | IllegalArgumentException | IllegalStateException e) {
            // The resolver has no solution, does not know the bundle, or is stopped.
            logger.log(Level.FINEST, "Unable to resolve bundle's dynamic import", e);
        }

        return null;
    }

    private void finishResolution(Solution solution) throws BundleException {
        BundleGeneration bundleGeneration = solution.getBundle();
        ArchiveStore currentStore = bundleGeneration.getArchiveStore();
        Set<Wire> wires = solution.getWires();

        for (Wire wire : wires) {
            wire.getExportDescription().incrementReferenceCount();
            recordFragmentExportWire(wire);
        }

        Set<String> exportedPackages = new HashSet<>();
        for (ExportDescription desc : currentStore.getExportDescriptions()) {
            exportedPackages.addAll(desc.getPackageNames());
        }
        List<ExportDescription> fragmentExports =
                ResolverUtils.collectFragmentExports(bundleGeneration, solution.getFragments());
        for (ExportDescription desc : fragmentExports) {
            exportedPackages.addAll(desc.getPackageNames());
        }

        List<Wire> requiredBundles = new ArrayList<>();
        for (Solution.RequiredBundleWrapper wrapper : solution.getRequiredBundles()) {
            Wire wire = wrapper.getWire();

            requiredBundles.add(wire);
            bundleGeneration.getRequiredBundles().add(wire.getBundleGeneration());

            if (wrapper.isReExport()) {
                exportedPackages.add(wire.getPackageName());
            }
        }

        List<FragmentGeneration> fragmentsById = new ArrayList<>(solution.getFragments());
        fragmentsById.sort(
                Comparator.comparingLong(fragment -> fragment.getBundleController().getBundleId()));

        // The bundle class loader searches the archive stores in iteration order.
        Set<ArchiveStore> archiveStores = new LinkedHashSet<>();
        archiveStores.add(currentStore);
        for (FragmentGeneration fragment : fragmentsById) {
            archiveStores.add(fragment.getArchiveStore());
        }

        List<ResourceLocation> resourceLocations = new ArrayList<>();
        Map<ResourceLocation, FragmentGeneration> fragmentLocations = new IdentityHashMap<>();
        List<FrameworkEvent> missingElements = new ArrayList<>();

        for (String element : currentStore.getBundleClassPath()) {
            ResourceLocation resourceLocation = currentStore.registerClassPathElement(element);
            if (resourceLocation == null) {
                for (FragmentGeneration fragment : solution.getFragments()) {
                    resourceLocation = fragment.getArchiveStore().registerClassPathElement(element);

                    if (resourceLocation != null) {
                        fragmentLocations.put(resourceLocation, fragment);
                        break;
                    }
                }
            }
            if (resourceLocation != null) {
                resourceLocations.add(resourceLocation);
            } else {
                BundleController host = bundleGeneration.getBundleController();
                FrameworkEvent event = missingClassPathElementEvent(host, element);
                missingElements.add(event);
            }
        }

        for (FragmentGeneration fragment : solution.getFragments()) {
            ArchiveStore archiveStore = fragment.getArchiveStore();

            for (String element : archiveStore.getBundleClassPath()) {
                ResourceLocation resourceLocation = archiveStore.registerClassPathElement(element);
                if (resourceLocation != null) {
                    fragmentLocations.put(resourceLocation, fragment);
                    resourceLocations.add(resourceLocation);
                } else {
                    BundleController owner = fragment.getBundleController();
                    FrameworkEvent event = missingClassPathElementEvent(owner, element);
                    missingElements.add(event);
                }
            }
        }

        String[] exports = exportedPackages.toArray(new String[exportedPackages.size()]);
        List<DynamicDescription> dynamicDescriptions = currentStore.getDynamicDescriptions();
        BundleClassLoader classLoader =
                privileged(
                        () ->
                                new BundleClassLoader(
                                        framework,
                                        bundleGeneration,
                                        wires,
                                        requiredBundles,
                                        exports,
                                        dynamicDescriptions,
                                        resourceLocations,
                                        archiveStores));

        classLoader.setFragmentLocations(fragmentLocations);
        bundleGeneration.setClassLoader(classLoader);

        bundleGeneration.setState(Bundle.RESOLVED);

        // A fragment is attached only after the class loader of its host exists.
        List<FragmentGeneration> resolvedFragments = new ArrayList<>();
        for (FragmentGeneration fragment : fragmentsById) {
            fragment.addHost(bundleGeneration);
            bundleGeneration.getFragments().add(fragment);

            if (fragment.getState() == Bundle.INSTALLED) {
                fragment.setState(Bundle.RESOLVED);
                resolvedFragments.add(fragment);
            }
        }

        for (FragmentGeneration fragment : resolvedFragments) {
            fireBundleEvent(new BundleEvent(BundleEvent.RESOLVED, fragment.getBundleController()));
        }
        fireBundleEvent(
                new BundleEvent(BundleEvent.RESOLVED, bundleGeneration.getBundleController()));

        for (FrameworkEvent event : missingElements) {
            fireFrameworkEvent(event);
        }
    }

    private static FrameworkEvent missingClassPathElementEvent(Bundle bundle, String element) {
        BundleException cause =
                new BundleException("Bundle-ClassPath entry " + element + " cannot be found");

        return new FrameworkEvent(FrameworkEvent.INFO, bundle, cause);
    }

    /**
     * Loads the bundle stores and the archive stores from the store. The method removes each bundle
     * store that is marked as uninstalled from the store. A failure to remove one gives a log
     * message. The method installs a bundle for each other bundle store and fires an {@code
     * INSTALLED} bundle event for it. If the framework rejects a stored bundle, or if a loaded
     * bundle has the same location or the same symbolic name and version, the method writes a log
     * message, does not install the bundle, and keeps its bundle store. The method increases the
     * bundle counter to at least the highest bundle id in the store.
     *
     * @throws FatalError if the store cannot load the bundle stores
     */
    public void loadBundles() {
        List<BundleStore> bundleStores;
        try {
            bundleStores = store.loadBundleStores();
        } catch (PapooseException pe) {
            throw new FatalError("Unable to load bundle stores", pe);
        }

        for (BundleStore bundleStore : bundleStores) {
            long bundleId = bundleStore.getBundleId();

            while (bundleCounter.get() < bundleId) {
                bundleCounter.incrementAndGet();
            }

            if (bundleStore.isUninstalled()) {
                removeUninstalledBundleStore(bundleId);
                continue;
            }

            try {
                loadBundle(bundleStore);
            } catch (BundleException be) {
                logger.log(Level.WARNING, "Unable to load bundle " + bundleId, be);
            }
        }
    }

    private void loadBundle(BundleStore bundleStore) throws BundleException {
        long bundleId = bundleStore.getBundleId();
        String location = bundleStore.getLocation();
        ArchiveStore archiveStore = store.loadArchiveStore(framework, bundleId);
        BundleController bundle = new BundleController(framework, bundleStore);

        Generation generation;
        NameVersionKey key;
        try {
            if (locations.containsKey(location)) {
                throw new BundleException("Bundle already registered at location " + location);
            }
            key = obtainNameVersionKey(archiveStore);

            BundleUtils.confirmRequiredExecutionEnvironment(
                    framework, archiveStore.getBundleRequiredExecutionEnvironment());

            generation = allocateGeneration(bundle, archiveStore);

            BundleUtils.confirmBootClasspathSupport(framework, generation);
        } catch (BundleException be) {
            archiveStore.close();
            throw be;
        }

        bundle.getGenerations().put(archiveStore.getGeneration(), generation);
        bundle.setCurrentGeneration(generation);

        if (key != null) {
            nameVersions.put(key, generation);
        }
        locations.put(location, bundle);
        installedBundles.put(bundleId, bundle);
        framework.getResolver().added(generation);

        bundleStore.markModified();

        generation.setState(Bundle.INSTALLED);

        fireBundleEvent(new BundleEvent(BundleEvent.INSTALLED, bundle));
    }

    private void removeUninstalledBundleStore(long bundleId) {
        try {
            store.removeBundleStore(bundleId);
        } catch (BundleException be) {
            logger.log(Level.WARNING, "Unable to remove bundle store " + bundleId, be);
        }
    }

    /**
     * Removes all bundles from this bundle manager and sets the bundle counter to 0. For each
     * generation of each bundle, the method closes the archive store and removes the class loader.
     * The method does not change the store.
     */
    public void unloadBundles() {
        try {
            writeLock();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }

        try {
            for (BundleController bundle : getBundles()) {
                for (Generation generation : bundle.getGenerations().values()) {
                    generation.getArchiveStore().close();

                    if (generation instanceof BundleGeneration) {
                        ((BundleGeneration) generation).setClassLoader(null);
                    }
                }
            }

            nameVersions.clear();
            locations.clear();
            installedBundles.clear();

            bundleCounter.set(0);
        } finally {
            writeUnlock();
        }
    }

    /**
     * Starts a bundle generation. If the generation is {@code STOPPING}, or if its activation is in
     * progress, the method throws an exception and does not change the bundle. For example, this
     * occurs if the {@code start} or {@code stop} method of a bundle activator starts its own
     * bundle. It also occurs if a synchronous bundle listener starts the bundle during its {@code
     * STARTING} event. If the generation is {@code ACTIVE}, the method does nothing. Otherwise, the
     * method first records the autostart setting for {@code options}, as {@link
     * BundleController#recordAutostart(int)} says. The method resolves the bundle if its state is
     * {@code INSTALLED}.
     *
     * <p>If {@code options} has {@link Bundle#START_ACTIVATION_POLICY} and the activation policy of
     * the bundle is lazy, the bundle waits for lazy activation. The first call sets the state to
     * {@code STARTING}, turns on lazy activation in the class loader, fires a {@code
     * LAZY_ACTIVATION} bundle event and returns. A later call returns. In all other cases, the
     * method activates the bundle, as {@link #performActivation(BundleGeneration)} says.
     *
     * <p>If the thread is interrupted immediately before the activation, the method throws an
     * exception. The state of the bundle and the interrupt flag of the thread do not change at this
     * step. The autostart setting stays recorded. An interrupt during the activation does not end
     * the start.
     *
     * @param bundleGeneration the bundle generation to start
     * @param options the options of {@link Bundle#start(int)}
     * @throws BundleException if the wait for the write lock of the generation takes more than 10
     *     seconds, if an interrupt stops that wait, if the generation is {@code STOPPING}, if its
     *     activation is in progress, if the bundle is uninstalled, if the resolution of the bundle
     *     fails, if the thread is interrupted before the activation, or if the activation fails
     */
    public void beginStart(BundleGeneration bundleGeneration, int options) throws BundleException {
        try {
            if (!bundleGeneration.getLock().writeLock().tryLock(10000, TimeUnit.MILLISECONDS)) {
                throw new BundleException("Timeout waiting for bundle to start");
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new BundleException("Request to start interrupted", ie);
        }

        try {
            // A stop and an activation hold the write lock. Only the thread that stops or activates
            // the bundle gets the next two exceptions.
            if (bundleGeneration.getState() == Bundle.STOPPING) {
                throw new BundleException(
                        "Unable to start a bundle while it stops",
                        BundleException.STATECHANGE_ERROR);
            }

            if (bundleGeneration.isActivating()) {
                throw new BundleException(
                        "Unable to start a bundle during its activation",
                        BundleException.STATECHANGE_ERROR);
            }

            requireNotUninstalled(bundleGeneration);

            if (bundleGeneration.getState() == Bundle.ACTIVE) {
                return;
            }

            BundleController bundleController = bundleGeneration.getBundleController();
            bundleController.recordAutostart(options);

            if (bundleGeneration.getState() == Bundle.INSTALLED) {
                boolean resolved;
                bundleGeneration.setResolvingForStart(true);
                try {
                    resolved = resolveInstalled(bundleController);
                } catch (BundleException be) {
                    if (be.getType() == BundleException.NATIVECODE_ERROR) {
                        throw be;
                    }
                    throw new BundleException("Unable to resolve bundle", be);
                } finally {
                    bundleGeneration.setResolvingForStart(false);
                }
                if (!resolved) {
                    throw new BundleException("Unable to resolve bundle");
                }
            }

            ArchiveStore archiveStore = bundleGeneration.getArchiveStore();
            LazyActivationDescription lazyActivationDescription =
                    archiveStore.getLazyActivationDescription();
            boolean usePolicy = (options & Bundle.START_ACTIVATION_POLICY) != 0;
            if (usePolicy && lazyActivationDescription.isLazyActivation()) {
                if (bundleGeneration.getState() != Bundle.STARTING) {
                    bundleGeneration.setState(Bundle.STARTING);

                    bundleGeneration.getClassLoader().setLazyActivation(true);

                    fireBundleEvent(new BundleEvent(BundleEvent.LAZY_ACTIVATION, bundleController));
                }

                return;
            }

            if (Thread.currentThread().isInterrupted()) {
                throw new BundleException(
                        "Request to start interrupted", new InterruptedException());
            }

            bundleGeneration.setState(Bundle.STARTING);

            activate(bundleGeneration);
        } finally {
            bundleGeneration.getLock().writeLock().unlock();
        }
    }

    /**
     * Activates a bundle generation in the {@code STARTING} state. For a generation in a different
     * state, or if the activation is in progress, the method does nothing. The method fires a
     * {@code STARTING} bundle event and turns off lazy activation in the class loader. If the
     * bundle has a bundle activator class, the method creates an instance and calls its {@code
     * start} method. Then the method sets the state to {@code ACTIVE} and fires a {@code STARTED}
     * bundle event.
     *
     * <p>If the activator fails, the method removes the activator from the bundle controller. A
     * later stop of the bundle does not call the {@code stop} method of that activator. Then the
     * method sets the state to {@code STOPPING} and fires a {@code STOPPING} bundle event. It
     * unregisters the services of the bundle, releases the services that the bundle uses and clears
     * the listeners of the bundle. Last, the method sets the state to {@code RESOLVED} and fires a
     * {@code STOPPED} bundle event.
     *
     * <p>If the bundle is uninstalled during the activation, the method throws an exception. The
     * bundle stays {@code UNINSTALLED}, and the method fires no more events. If the {@code start}
     * method of the activator was called, the method also releases the services and clears the
     * listeners.
     *
     * @param bundleGeneration the bundle generation to activate
     * @throws BundleException if the wait for the write lock of the generation takes more than 10
     *     seconds, if an interrupt stops that wait, if the bundle is uninstalled during the
     *     activation, or if the method cannot load, create or start the bundle activator
     */
    public void performActivation(BundleGeneration bundleGeneration) throws BundleException {
        try {
            if (!bundleGeneration.getLock().writeLock().tryLock(10000, TimeUnit.MILLISECONDS)) {
                throw new BundleException("Timeout waiting for bundle to start");
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new BundleException("Interrupted while waiting to start bundle", ie);
        }

        try {
            if (bundleGeneration.getState() != Bundle.STARTING || bundleGeneration.isActivating()) {
                return;
            }

            activate(bundleGeneration);
        } finally {
            bundleGeneration.getLock().writeLock().unlock();
        }
    }

    /**
     * Activates a bundle generation, as {@link #performActivation(BundleGeneration)} says. The
     * caller holds the write lock of the generation. The generation is in the {@code STARTING}
     * state.
     */
    private void activate(BundleGeneration bundleGeneration) throws BundleException {
        final BundleController bundleController = bundleGeneration.getBundleController();
        ArchiveStore archiveStore = bundleGeneration.getArchiveStore();

        bundleGeneration.setActivating(true);
        try {
            fireBundleEvent(new BundleEvent(BundleEvent.STARTING, bundleController));
        } finally {
            bundleGeneration.setActivating(false);
        }

        requireNotUninstalled(bundleGeneration);

        bundleGeneration.getClassLoader().setLazyActivation(false);

        Throwable throwable;
        String error;
        String bundleActivatorClassName = archiveStore.getBundleActivatorClass();
        try {
            if (bundleActivatorClassName != null) {
                bundleGeneration.setActivating(true);
                try {
                    startActivator(bundleGeneration, bundleActivatorClassName);
                } finally {
                    bundleGeneration.setActivating(false);
                }
            }

            requireNotUninstalled(bundleGeneration);

            bundleGeneration.setState(Bundle.ACTIVE);

            fireBundleEvent(new BundleEvent(BundleEvent.STARTED, bundleController));

            return;
        } catch (ClassNotFoundException cnfe) {
            error = "Unable to load bundle activator class";
            throwable = cnfe;
        } catch (InstantiationException ie) {
            error = "Unable to instantiate bundle activator class";
            throwable = ie;
        } catch (IllegalAccessException iae) {
            error = "Unable to instantiate bundle activator class";
            throwable = iae;
        } catch (ClassCastException cce) {
            error = "Bundle activator not an instance of BundleActivator";
            throwable = cce;
        } catch (Throwable t) {
            error = "Unable to start bundle activator class";
            throwable = t;
        }

        bundleController.setBundleActivator(null);

        if (bundleGeneration.getState() != Bundle.UNINSTALLED) {
            bundleGeneration.setState(Bundle.STOPPING);

            try {
                fireBundleEvent(new BundleEvent(BundleEvent.STOPPING, bundleController));
            } catch (RuntimeException | Error e) {
                throwable = ServiceRegistry.combine(throwable, e);
            }
        }

        releaseResources(bundleController, throwable);

        if (bundleGeneration.getState() != Bundle.UNINSTALLED) {
            bundleGeneration.setState(Bundle.RESOLVED);

            fireBundleEvent(new BundleEvent(BundleEvent.STOPPED, bundleController));
        }

        throw new BundleException(error + " for " + bundleActivatorClassName, throwable);
    }

    private static void requireNotUninstalled(BundleGeneration generation) throws BundleException {
        if (generation.getState() == Bundle.UNINSTALLED) {
            throw new BundleException(
                    "Unable to start an uninstalled bundle", BundleException.STATECHANGE_ERROR);
        }
    }

    /**
     * Creates the bundle activator of a bundle generation, gives it to the bundle controller and
     * calls its {@code start} method.
     */
    private void startActivator(BundleGeneration bundleGeneration, String className)
            throws Exception {
        final BundleController bundleController = bundleGeneration.getBundleController();
        Class<?> bundleActivatorClass = bundleGeneration.getClassLoader().loadClass(className);

        if (bundleActivatorClass == null) {
            throw new BundleException("Bundle activator class " + className + " not found");
        }

        final BundleActivator bundleActivator =
                (BundleActivator) bundleActivatorClass.newInstance();

        bundleController.setBundleActivator(bundleActivator);

        SecurityUtils.doPrivilegedExceptionAction(
                () -> {
                    bundleActivator.start(bundleController.getBundleContext());
                    return null;
                },
                framework.getAcc());
    }

    /**
     * Stops a bundle generation. If its activation is in progress, the method throws an exception
     * and does not change the bundle. For example, this occurs if the {@code start} method of a
     * bundle activator stops its own bundle. If {@code options} does not have {@link
     * Bundle#STOP_TRANSIENT}, the method sets the autostart setting of the bundle to {@link
     * AutostartSetting#STOPPED}. If the generation is not {@code ACTIVE} and does not wait for lazy
     * activation, the method does nothing more.
     *
     * <p>For an active generation, or a generation that waits for lazy activation, the method turns
     * off lazy activation in the class loader, sets the state to {@code STOPPING} and fires a
     * {@code STOPPING} bundle event. It calls {@link #performDeactivation(BundleController)},
     * unregisters the services of the bundle, releases the services that the bundle uses and clears
     * the listeners of the bundle. If the bundle is uninstalled during the deactivation, the method
     * throws a {@link BundleException} at this step. Otherwise, it sets the state to {@code
     * RESOLVED} and fires a {@code STOPPED} bundle event.
     *
     * @param bundleGeneration the bundle generation to stop
     * @param options the options of {@link Bundle#stop(int)}
     * @throws BundleException if the wait for the write lock of the generation takes more than 10
     *     seconds, if an interrupt stops that wait, if its activation is in progress, if the bundle
     *     is uninstalled during the deactivation, or if the deactivation or the release of the
     *     services throws an exception. For such a failure, the method completes the stop before it
     *     throws the exception.
     */
    public void beginStop(BundleGeneration bundleGeneration, int options) throws BundleException {
        try {
            if (!bundleGeneration.getLock().writeLock().tryLock(10000, TimeUnit.MILLISECONDS)) {
                throw new BundleException("Timeout waiting for bundle to stop");
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new BundleException("Interrupted while waiting to stop bundle", ie);
        }

        try {
            // An activation holds the write lock. Only the thread that activates the bundle gets
            // this exception.
            if (bundleGeneration.isActivating()) {
                throw new BundleException(
                        "Unable to stop a bundle during its activation",
                        BundleException.STATECHANGE_ERROR);
            }

            BundleController bundleController = bundleGeneration.getBundleController();

            if ((options & Bundle.STOP_TRANSIENT) == 0) {
                bundleController.setAutostart(AutostartSetting.STOPPED);
            }

            if (bundleGeneration.getState() != Bundle.ACTIVE
                    && !isWaitingForLazyActivation(bundleGeneration)) {
                return;
            }

            bundleGeneration.getClassLoader().setLazyActivation(false);

            bundleGeneration.setState(Bundle.STOPPING);

            fireBundleEvent(new BundleEvent(BundleEvent.STOPPING, bundleController));

            Throwable throwable = null;
            try {
                performDeactivation(bundleController);
            } catch (Throwable t) {
                throwable = t;
            }

            throwable = releaseResources(bundleController, throwable);

            if (bundleGeneration.getState() == Bundle.UNINSTALLED) {
                throw new BundleException(
                        "Bundle was uninstalled while its activator stopped", throwable);
            }

            bundleGeneration.setState(Bundle.RESOLVED);

            fireBundleEvent(new BundleEvent(BundleEvent.STOPPED, bundleController));

            if (throwable != null) {
                throw new BundleException("Errors stopping bundle", throwable);
            }
        } finally {
            bundleGeneration.getLock().writeLock().unlock();
        }
    }

    /**
     * Unregisters the services of a bundle, releases the services that the bundle uses and clears
     * the listeners of the bundle. An exception in one step does not prevent the next steps.
     *
     * @param bundleController the bundle
     * @param failure the exception that the bundle activator threw, or {@code null}
     * @return {@code failure} with the exceptions of the steps as suppressed exceptions. If {@code
     *     failure} is {@code null}, the first exception of the steps, or {@code null} if no step
     *     throws an exception.
     */
    private Throwable releaseResources(BundleController bundleController, Throwable failure) {
        ServiceRegistry serviceRegistry = framework.getServiceRegistry();
        List<Runnable> steps =
                Arrays.asList(
                        () -> serviceRegistry.unregister(bundleController),
                        () -> serviceRegistry.ungetService(bundleController),
                        bundleController::clearListeners);

        Throwable result = failure;
        for (Runnable step : steps) {
            try {
                step.run();
            } catch (Throwable t) {
                result = ServiceRegistry.combine(result, t);
            }
        }

        return result;
    }

    /**
     * Returns {@code true} if a generation waits for lazy activation. Such a generation is in the
     * {@code STARTING} state, and its class loader activates it at the first class load.
     *
     * @param generation the generation
     * @return {@code true} if the generation waits for lazy activation
     */
    private static boolean isWaitingForLazyActivation(Generation generation) {
        if (!(generation instanceof BundleGeneration) || generation.getState() != Bundle.STARTING) {
            return false;
        }

        BundleClassLoader classLoader = ((BundleGeneration) generation).getClassLoader();

        return classLoader != null && classLoader.isLazyActivation();
    }

    /**
     * Removes the bundle activator of a bundle from the bundle controller. Then the method calls
     * the {@code stop} method of the bundle activator. A later deactivation does not call that
     * bundle activator again, even if its {@code stop} method throws an exception. If the bundle
     * has no bundle activator, the method does nothing.
     *
     * @param bundleController the bundle to deactivate
     * @throws Exception the exception that the {@code stop} method of the bundle activator throws
     */
    public void performDeactivation(final BundleController bundleController) throws Exception {
        final BundleActivator bundleActivator = bundleController.getBundleActivator();

        if (bundleActivator != null) {
            bundleController.setBundleActivator(null);

            SecurityUtils.doPrivilegedExceptionAction(
                    () -> {
                        bundleActivator.stop(bundleController.getBundleContext());
                        return null;
                    },
                    framework.getAcc());
        }
    }

    /**
     * Uninstalls a bundle. If the current generation is {@code ACTIVE}, the method stops it first.
     * A failure of the stop gives a framework {@code ERROR} event. If the calling thread activates
     * the bundle at this time, the stop fails, and the method uninstalls the bundle. The activation
     * then fails. The method tells the resolver to remove each generation that no bundle uses. A
     * bundle uses a generation if it imports an export of the generation or of a fragment that is
     * attached to the generation, or if one of its generations requires the generation through
     * {@code Require-Bundle}. A host uses each fragment generation that is attached to it. For each
     * removed generation, the method subtracts one from the reference count of each export that a
     * wire of the generation uses. For each removed bundle generation, the method also detaches the
     * attached fragments.
     *
     * <p>If no bundle uses a generation of the bundle, the method removes the bundle from this
     * bundle manager and from the store. Otherwise, the method marks the bundle store as
     * uninstalled, and {@link #loadBundles()} removes it at the next launch of the framework. The
     * method also marks the bundle store if the calling thread holds only the read lock of the
     * bundle controller. Other threads can read the archive in this case. If the state of the
     * current generation is {@code RESOLVED} after the stop, the method fires an {@code UNRESOLVED}
     * bundle event. The method then sets the state to {@code UNINSTALLED} and fires an {@code
     * UNINSTALLED} bundle event. Last, the method fires an {@code UNRESOLVED} bundle event for each
     * detached fragment that has no host left. The current generation can be a fragment generation.
     *
     * @param bundle the bundle to uninstall
     * @throws BundleException if the wait for the write lock of the current bundle generation takes
     *     more than 10 seconds, if an interrupt stops that wait, or if the store cannot remove the
     *     bundle store
     */
    public void uninstall(Bundle bundle) throws BundleException {
        BundleController bundleController = (BundleController) bundle;
        Generation currentGeneration = bundleController.getCurrentGeneration();
        Lock lock =
                currentGeneration instanceof BundleGeneration
                        ? ((BundleGeneration) currentGeneration).getLock().writeLock()
                        : null;

        try {
            if (lock != null && !lock.tryLock(10000, TimeUnit.MILLISECONDS)) {
                throw new BundleException("Timeout waiting for bundle to start");
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new BundleException("Interrupted while waiting to start bundle", ie);
        }

        try {
            if (currentGeneration.getState() == Bundle.ACTIVE || isActivating(currentGeneration)) {
                try {
                    beginStop((BundleGeneration) currentGeneration, 0);
                } catch (Throwable throwable) {
                    fireFrameworkEvent(new FrameworkEvent(FrameworkEvent.ERROR, bundle, throwable));
                }
            }

            boolean resolved = currentGeneration.getState() == Bundle.RESOLVED;

            bundleController.keepUninstalledHeaders();

            Set<Generation> unused = new HashSet<>(bundleController.getGenerations().values());
            boolean remove = true;
            for (Generation generation : bundleController.getGenerations().values()) {
                if (isInUse(generation)) {
                    unused.remove(generation);
                    remove = false;
                }
            }

            List<FragmentGeneration> detached = new ArrayList<>();
            for (Generation generation : unused) {
                removeGeneration(generation);

                if (generation instanceof BundleGeneration) {
                    detached.addAll(detachFragments((BundleGeneration) generation));
                }
            }

            // Uninstall always removes the location and the name and version of the bundle. It
            // keeps the bundle id and the bundle store while other bundles use its exports.
            String location = null;
            for (Map.Entry<String, BundleController> entry : locations.entrySet()) {
                if (entry.getValue() == bundleController) {
                    location = entry.getKey();
                    break;
                }
            }
            if (location != null) {
                locations.remove(location);
            } else {
                assert false;
            }

            Set<NameVersionKey> keys = new HashSet<>();
            for (Generation generation : bundleController.getGenerations().values()) {
                for (Map.Entry<NameVersionKey, Generation> entry : nameVersions.entrySet()) {
                    if (entry.getValue() == generation) {
                        keys.add(entry.getKey());
                    }
                }
            }
            for (NameVersionKey key : keys) {
                nameVersions.remove(key);
            }

            if (remove) {
                Long bundleId = null;
                for (Map.Entry<Long, BundleController> entry : installedBundles.entrySet()) {
                    if (entry.getValue() == bundleController) {
                        bundleId = entry.getKey();
                        break;
                    }
                }
                if (bundleId != null) {
                    installedBundles.remove(bundleId);
                } else {
                    assert false;
                }
            }

            if (remove && !bundleController.holdsOnlyReadLock()) {
                removeBundleStore(bundleController.getBundleId());
            } else {
                BundleStore bundleStore = bundleController.getBundleStore();
                privileged(
                        () -> {
                            bundleStore.markUninstalled();
                            return null;
                        });
            }

            if (resolved) {
                fireBundleEvent(new BundleEvent(BundleEvent.UNRESOLVED, bundleController));
            }

            currentGeneration.setState(Bundle.UNINSTALLED);

            fireBundleEvent(new BundleEvent(BundleEvent.UNINSTALLED, bundleController));

            for (FragmentGeneration fragment : detached) {
                fireBundleEvent(
                        new BundleEvent(BundleEvent.UNRESOLVED, fragment.getBundleController()));
            }
        } finally {
            if (lock != null) {
                lock.unlock();
            }
        }
    }

    /**
     * Updates a bundle from an input stream. The method installs the new archive as a new
     * generation of the same bundle. The bundle keeps its id, location and autostart setting.
     *
     * <p>If the calling thread activates or stops the bundle at this time, the method throws an
     * exception and does not change the bundle. For example, this occurs if the {@code start} or
     * {@code stop} method of a bundle activator updates its own bundle. The same applies if the
     * calling thread holds only the read lock of the bundle controller.
     *
     * <p>The method takes these steps:
     *
     * <ol>
     *   <li>If the state of the current generation is {@code ACTIVE}, {@code STARTING} or {@code
     *       STOPPING}, the method stops it with {@link Bundle#STOP_TRANSIENT} through the start
     *       manager. A {@link BundleException} from the stop ends the update.
     *   <li>If {@code inputStream} is {@code null}, the method opens the {@code
     *       Bundle-UpdateLocation} URL of the current generation, or else the location of the
     *       bundle through the {@link LocationMapper} of the framework.
     *   <li>The method installs the new generation and makes it current. The caller must have
     *       {@link AdminPermission#LIFECYCLE} for the bundle with the new generation.
     *   <li>If no bundle imports an export of the old generation or requires the old generation,
     *       the method removes the old generation and its archive store. Otherwise, the old
     *       generation stays in the resolver until {@link
     *       #removeStaleGenerations(BundleController)} removes it.
     *   <li>The method fires an {@code UPDATED} bundle event. Then it fires an {@code UNRESOLVED}
     *       bundle event for each fragment that the removal of the old generation detached and that
     *       has no host left.
     *   <li>If the old generation was {@code ACTIVE}, the method starts the new generation with
     *       {@link Bundle#START_TRANSIENT}. If the old generation waited for lazy activation, the
     *       method also gives {@link Bundle#START_ACTIVATION_POLICY}. A failure of this start gives
     *       a framework {@code ERROR} event.
     * </ol>
     *
     * <p>If the install of the new generation fails, the method removes the new archive store,
     * keeps the old generation as the current generation and starts it again as step 6 says. Then
     * the method throws the exception. The method fires no {@code UPDATED} event in this case.
     *
     * <p>The method always closes the input stream. The caller holds a lock of the bundle
     * controller.
     *
     * @param bundle the bundle to update
     * @param inputStream the stream of the new bundle archive, or {@code null}
     * @throws BundleException if the calling thread activates or stops the bundle at this time, if
     *     it holds only the read lock of the bundle controller, if the stop of step 1 fails, if the
     *     method cannot open the stream, if the new archive is not a valid bundle, if an installed
     *     bundle of a different bundle has the same symbolic name and version, or if the install
     *     fails. The method also throws this exception if an interrupt stops the wait for the write
     *     lock of this bundle manager.
     * @throws SecurityException if the caller does not have {@link AdminPermission#LIFECYCLE} for
     *     the bundle with the new generation
     */
    public void update(BundleController bundle, InputStream inputStream) throws BundleException {
        Generation oldGeneration = bundle.getCurrentGeneration();
        int restartOptions = restartOptions(oldGeneration);

        try {
            stopForUpdate(oldGeneration);
        } catch (BundleException be) {
            closeStream(inputStream);
            throw be;
        }

        Generation newGeneration;
        List<FragmentGeneration> detached = new ArrayList<>();
        try {
            newGeneration = installUpdate(bundle, oldGeneration, inputStream, detached);
        } catch (BundleException | SecurityException e) {
            restart(bundle, oldGeneration, restartOptions);
            throw e;
        }

        fireBundleEvent(new BundleEvent(BundleEvent.UPDATED, bundle));

        for (FragmentGeneration fragment : detached) {
            fireBundleEvent(
                    new BundleEvent(BundleEvent.UNRESOLVED, fragment.getBundleController()));
        }

        restart(bundle, newGeneration, restartOptions);
    }

    /**
     * Returns the start options that restart a generation after an update.
     *
     * @param generation the current generation before the update
     * @return the start options, or {@link #NO_RESTART} if the update does not restart the bundle
     */
    private static int restartOptions(Generation generation) {
        if (generation.getState() == Bundle.ACTIVE) {
            return Bundle.START_TRANSIENT;
        }
        if (isWaitingForLazyActivation(generation)) {
            return Bundle.START_TRANSIENT | Bundle.START_ACTIVATION_POLICY;
        }

        return NO_RESTART;
    }

    private static boolean isActivating(Generation generation) {
        return generation instanceof BundleGeneration
                && ((BundleGeneration) generation).isActivating();
    }

    private void stopForUpdate(Generation generation) throws BundleException {
        if (generation.getBundleController().holdsOnlyReadLock()) {
            throw new BundleException(
                    "Unable to update a bundle while the thread uses it",
                    BundleException.STATECHANGE_ERROR);
        }

        if (!(generation instanceof BundleGeneration)) {
            return;
        }

        BundleGeneration bundleGeneration = (BundleGeneration) generation;
        int state = bundleGeneration.getState();
        if (state == Bundle.STOPPING && bundleGeneration.isWriteLockedByCurrentThread()) {
            throw new BundleException(
                    "Unable to update a bundle while it stops", BundleException.STATECHANGE_ERROR);
        }

        if (state == Bundle.ACTIVE || state == Bundle.STARTING || state == Bundle.STOPPING) {
            framework.requestStop(bundleGeneration, Bundle.STOP_TRANSIENT);
        }
    }

    private void restart(BundleController bundle, Generation generation, int options) {
        if (options == NO_RESTART || !(generation instanceof BundleGeneration)) {
            return;
        }

        try {
            framework.requestStart((BundleGeneration) generation, options);
        } catch (BundleException be) {
            fireFrameworkEvent(new FrameworkEvent(FrameworkEvent.ERROR, bundle, be));
        }
    }

    private Generation installUpdate(
            BundleController bundle,
            Generation oldGeneration,
            InputStream inputStream,
            List<FragmentGeneration> detached)
            throws BundleException {
        InputStream source = inputStream;
        try {
            if (source == null) {
                source = openUpdateStream(bundle, oldGeneration);
            }

            try {
                writeLock();
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw new BundleException("Request for update interrupted", ie);
            }

            try {
                return replaceGeneration(bundle, oldGeneration, source, detached);
            } finally {
                writeUnlock();
            }
        } finally {
            closeStream(source);
        }
    }

    private InputStream openUpdateStream(BundleController bundle, Generation generation)
            throws BundleException {
        URL updateLocation = generation.getArchiveStore().getBundleUpdateLocation();
        String location = bundle.getBundleStore().getLocation();

        try {
            if (updateLocation != null) {
                return updateLocation.openStream();
            }

            LocationMapper mapper =
                    (LocationMapper) framework.getProperty(LocationMapper.LOCATION_MANAGER);

            return mapper.mapLocationString(location);
        } catch (IOException | PapooseException e) {
            throw new BundleException("Unable to open a stream to update bundle " + location, e);
        }
    }

    /**
     * Installs a new generation from a stream and makes it the current generation. The caller holds
     * the write lock of this bundle manager. If the install fails, the old generation stays current
     * and the method removes the new archive store. The method allocates the archive store with the
     * permissions of the framework, not of the caller. If the method removes the old generation, it
     * adds each detached fragment that has no host left to {@code detached}.
     */
    private Generation replaceGeneration(
            BundleController bundle,
            Generation oldGeneration,
            InputStream inputStream,
            List<FragmentGeneration> detached)
            throws BundleException {
        long bundleId = bundle.getBundleId();

        ArchiveStore archiveStore;
        try {
            archiveStore =
                    privileged(() -> store.allocateArchiveStore(framework, bundleId, inputStream));
        } catch (RuntimeException e) {
            throw new BundleException("Unable to update bundle " + bundleId, e);
        }

        Generation newGeneration;
        NameVersionKey key;
        try {
            key = obtainUpdateKey(bundle, archiveStore);

            BundleUtils.confirmRequiredExecutionEnvironment(
                    framework, archiveStore.getBundleRequiredExecutionEnvironment());

            newGeneration = allocateGeneration(bundle, archiveStore);

            bundle.getGenerations().put(archiveStore.getGeneration(), newGeneration);
            bundle.setCurrentGeneration(newGeneration);

            SecurityUtils.checkAdminPermission(bundle, AdminPermission.LIFECYCLE);
            if (newGeneration instanceof ExtensionGeneration) {
                SecurityUtils.checkAdminPermission(bundle, AdminPermission.EXTENSIONLIFECYCLE);
            }

            BundleUtils.confirmBootClasspathSupport(framework, newGeneration);
        } catch (BundleException | SecurityException e) {
            discardGeneration(bundle, oldGeneration, archiveStore, e);
            throw e;
        } catch (RuntimeException e) {
            BundleException be = new BundleException("Unable to update bundle " + bundleId, e);
            discardGeneration(bundle, oldGeneration, archiveStore, be);
            throw be;
        }

        nameVersions.values().remove(oldGeneration);
        if (key != null) {
            nameVersions.put(key, newGeneration);
        }

        if (!isInUse(oldGeneration)) {
            try {
                dropGeneration(bundle, oldGeneration, detached);
            } catch (BundleException be) {
                logger.log(Level.WARNING, "Unable to remove old generation of " + bundleId, be);
            }
        }

        framework.getResolver().added(newGeneration);

        bundle.getBundleStore().markModified();

        newGeneration.setState(Bundle.INSTALLED);

        return newGeneration;
    }

    /**
     * Returns the key of the symbolic name and the version of the archive store of an update.
     *
     * @param bundle the bundle that the method updates
     * @param archiveStore the archive store of the new generation
     * @return the key, or {@code null} if the archive store has no symbolic name
     * @throws BundleException if a different installed bundle has the same symbolic name and
     *     version
     */
    private NameVersionKey obtainUpdateKey(BundleController bundle, ArchiveStore archiveStore)
            throws BundleException {
        String symbolicName = archiveStore.getBundleSymbolicName();
        if (symbolicName == null) {
            return null;
        }

        NameVersionKey key = new NameVersionKey(symbolicName, archiveStore.getBundleVersion());
        Generation holder = nameVersions.get(key);
        if (holder != null && holder.getBundleController() != bundle) {
            throw new BundleException(
                    "Bundle already registered with name "
                            + key.getSymbolicName()
                            + " and version "
                            + key.getVersion());
        }

        return key;
    }

    private void discardGeneration(
            BundleController bundle,
            Generation oldGeneration,
            ArchiveStore archiveStore,
            Exception failure) {
        int generation = archiveStore.getGeneration();

        bundle.getGenerations().remove(generation);
        bundle.setCurrentGeneration(oldGeneration);

        archiveStore.close();
        try {
            privileged(
                    () -> {
                        store.removeArchiveStore(bundle.getBundleId(), generation);
                        return null;
                    });
        } catch (BundleException be) {
            failure.addSuppressed(be);
        }
    }

    /**
     * Returns {@code true} if a bundle uses a generation. A bundle uses a generation if it imports
     * an export of the generation or of a fragment that is attached to the generation, or if one of
     * its generations requires the generation through {@code Require-Bundle}. A host uses each
     * fragment generation that is attached to it. The caller holds the write lock of this bundle
     * manager.
     *
     * @param generation the generation
     * @return {@code true} if a bundle uses the generation
     */
    private boolean isInUse(Generation generation) {
        if (generation instanceof FragmentGeneration) {
            return !((FragmentGeneration) generation).getHosts().isEmpty();
        }

        if (isImported(generation)) {
            return true;
        }
        if (fragmentExportWires.containsValue(generation)) {
            return true;
        }

        for (BundleController bundle : installedBundles.values()) {
            for (Generation candidate : bundle.getGenerations().values()) {
                if (candidate instanceof BundleGeneration
                        && ((BundleGeneration) candidate)
                                .getRequiredBundles()
                                .contains(generation)) {
                    return true;
                }
            }
        }

        return false;
    }

    private static boolean isImported(Generation generation) {
        for (ExportDescription description : generation.getArchiveStore().getExportDescriptions()) {
            if (description.getReferenceCount() > 0) {
                return true;
            }
        }

        return false;
    }

    /**
     * Removes a generation that is not the current generation of a bundle. The method tells the
     * resolver to remove the generation and subtracts one from the reference count of each export
     * that a wire of the generation uses. It detaches the attached fragments, removes the class
     * loader, closes the archive store and removes the archive store from the store. The method
     * removes the archive store with the permissions of the framework, not of the caller. Each
     * detached fragment that has no other host goes to the {@code INSTALLED} state, and the method
     * adds it to {@code detached}. The method fires no bundle event.
     */
    private void dropGeneration(
            BundleController bundle, Generation generation, List<FragmentGeneration> detached)
            throws BundleException {
        removeGeneration(generation);
        if (generation instanceof BundleGeneration) {
            detached.addAll(detachFragments((BundleGeneration) generation));
            detach((BundleGeneration) generation);
        }

        bundle.getGenerations().remove(generation.getGeneration());

        generation.getArchiveStore().close();
        privileged(
                () -> {
                    store.removeArchiveStore(bundle.getBundleId(), generation.getGeneration());
                    return null;
                });
    }

    /**
     * Removes each generation of a bundle that is not the current generation. An update keeps the
     * old generation of a bundle while other bundles use its exports. For each such generation, the
     * method tells the resolver to remove the generation and subtracts one from the reference count
     * of each export that a wire of the generation uses. It detaches the attached fragments,
     * removes the class loader and removes the archive store from the store.
     *
     * <p>The caller holds the write lock of this bundle manager.
     *
     * @param bundle the bundle
     * @throws BundleException if the store cannot remove an archive store. The method removes the
     *     other generations first.
     */
    public void removeStaleGenerations(BundleController bundle) throws BundleException {
        Generation current = bundle.getCurrentGeneration();
        List<Generation> stale = new ArrayList<>(bundle.getGenerations().values());
        stale.remove(current);

        BundleException failure = null;
        for (Generation generation : stale) {
            try {
                dropGeneration(bundle, generation, new ArrayList<>());
            } catch (BundleException be) {
                if (failure == null) {
                    failure = be;
                } else {
                    failure.addSuppressed(be);
                }
            }
        }

        if (failure != null) {
            throw failure;
        }
    }

    private void closeStream(InputStream inputStream) {
        if (inputStream == null) {
            return;
        }

        try {
            inputStream.close();
        } catch (IOException ioe) {
            // A failure to close the stream does not change the result of the update.
            logger.log(Level.FINEST, "Unable to close stream", ioe);
        }
    }

    /**
     * Records a wire if it uses an export of a fragment. A wire to an export that the archive of
     * the exporter declares is not recorded. For each other wire, the method compares the export
     * description of the wire with the export descriptions of each fragment generation of each
     * installed bundle.
     *
     * @param wire the wire
     */
    private void recordFragmentExportWire(Wire wire) {
        ExportDescription description = wire.getExportDescription();
        if (declares(wire.getBundleGeneration(), description)) {
            return;
        }

        List<BundleController> bundles;
        synchronized (installedBundles) {
            bundles = new ArrayList<>(installedBundles.values());
        }

        for (BundleController bundle : bundles) {
            for (Generation generation : bundle.getGenerations().values()) {
                if (generation instanceof FragmentGeneration && declares(generation, description)) {
                    fragmentExportWires.put(wire, wire.getBundleGeneration());
                    return;
                }
            }
        }
    }

    private static boolean declares(Generation generation, ExportDescription description) {
        for (ExportDescription candidate : generation.getArchiveStore().getExportDescriptions()) {
            if (candidate == description) {
                return true;
            }
        }

        return false;
    }

    private void removeGeneration(Generation generation) {
        framework.getResolver().removed(generation);
        releaseWires(generation);
    }

    private void releaseWires(Generation generation) {
        if (!(generation instanceof BundleGeneration)) {
            return;
        }

        BundleClassLoader classLoader = ((BundleGeneration) generation).getClassLoader();
        if (classLoader == null) {
            return;
        }

        for (Wire wire : classLoader.getWires()) {
            wire.getExportDescription().decrementReferenceCount();
            fragmentExportWires.remove(wire);
        }
    }

    /**
     * Detaches the fragments of a bundle generation, clears its required bundles and removes its
     * class loader. The method fires no bundle event.
     *
     * @param bundleGeneration the host bundle generation
     * @see #detachFragments(BundleGeneration)
     */
    private static void detach(BundleGeneration bundleGeneration) {
        detachFragments(bundleGeneration);
        bundleGeneration.getRequiredBundles().clear();
        bundleGeneration.setClassLoader(null);
    }

    /**
     * Detaches the fragments of a bundle generation. Each detached fragment that has no other host
     * and is {@code RESOLVED} goes to the {@code INSTALLED} state. The method does not change the
     * class loader of the bundle generation and fires no bundle event.
     *
     * @param bundleGeneration the host bundle generation
     * @return the fragments that went to the {@code INSTALLED} state
     */
    private static List<FragmentGeneration> detachFragments(BundleGeneration bundleGeneration) {
        List<FragmentGeneration> unresolved = new ArrayList<>();
        for (FragmentGeneration fragment : bundleGeneration.getFragments()) {
            fragment.removeHost(bundleGeneration);

            if (fragment.getHosts().isEmpty() && fragment.getState() == Bundle.RESOLVED) {
                fragment.setState(Bundle.INSTALLED);
                unresolved.add(fragment);
            }
        }
        bundleGeneration.getFragments().clear();

        return unresolved;
    }

    /**
     * Returns a resolved bundle to the {@code INSTALLED} state. The method subtracts one from the
     * reference count of each export that a wire of the current generation uses. It detaches the
     * attached fragments, clears the required bundles and removes the class loader of the
     * generation. Each detached fragment that has no other host goes to the {@code INSTALLED}
     * state. The method fires no bundle event.
     *
     * <p>If the current generation is not a {@link BundleGeneration}, or if its state is {@code
     * INSTALLED} or {@code UNINSTALLED}, the method does nothing. The caller holds the write lock
     * of this bundle manager.
     *
     * @param bundle the bundle to unresolve
     * @throws BundleException if the state of the current generation is {@code ACTIVE} or {@code
     *     STOPPING}, if the wait for the write lock of the generation takes more than 10 seconds,
     *     or if an interrupt stops that wait
     */
    public void unresolve(BundleController bundle) throws BundleException {
        Generation generation = bundle.getCurrentGeneration();
        if (!(generation instanceof BundleGeneration)) {
            return;
        }

        BundleGeneration bundleGeneration = (BundleGeneration) generation;
        Lock lock = bundleGeneration.getLock().writeLock();
        try {
            if (!lock.tryLock(10000, TimeUnit.MILLISECONDS)) {
                throw new BundleException("Timeout waiting for bundle to unresolve");
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new BundleException("Interrupted while waiting to unresolve bundle", ie);
        }

        try {
            int state = bundleGeneration.getState();
            if (state == Bundle.INSTALLED || state == Bundle.UNINSTALLED) {
                return;
            }
            if (state == Bundle.ACTIVE || state == Bundle.STOPPING) {
                throw new BundleException("Cannot unresolve an active bundle " + bundle);
            }

            releaseWires(bundleGeneration);
            detach(bundleGeneration);

            bundleGeneration.setState(Bundle.INSTALLED);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Removes an uninstalled bundle that this bundle manager still holds because other bundles use
     * its exports. For each generation, the method tells the resolver to remove the generation and
     * subtracts one from the reference count of each export that a wire of the generation uses. For
     * a bundle generation, the method also detaches the attached fragments, clears the required
     * bundles and removes the class loader. Then the method removes the bundle from this bundle
     * manager and from the store. The method removes the bundle store with the permissions of the
     * framework, not of the caller.
     *
     * <p>If this bundle manager does not hold the bundle, the method does nothing. The caller holds
     * the write lock of this bundle manager.
     *
     * @param bundle the uninstalled bundle to remove
     * @throws BundleException if the store cannot remove the bundle store
     */
    public void removeUninstalled(BundleController bundle) throws BundleException {
        long bundleId = bundle.getBundleId();
        if (!installedBundles.remove(bundleId, bundle)) {
            return;
        }

        for (Generation generation : bundle.getGenerations().values()) {
            removeGeneration(generation);

            if (generation instanceof BundleGeneration) {
                detach((BundleGeneration) generation);
            }
        }

        removeBundleStore(bundleId);
    }

    /**
     * Delivers a bundle event to the bundle listeners of all installed bundles. The method calls
     * each synchronous bundle listener in the calling thread. For an event that is not {@code
     * LAZY_ACTIVATION}, {@code STARTING} or {@code STOPPING}, the method also calls each bundle
     * listener on the serial executor of its bundle. If a listener throws, the method fires a
     * framework {@code ERROR} event.
     *
     * @param event the bundle event
     */
    public void fireBundleEvent(final BundleEvent event) {
        Collection<BundleController> bundles = installedBundles.values();

        for (BundleController bundle : bundles) {
            for (BundleListener listener : bundle.getSyncBundleListeners()) {
                try {
                    SecurityUtils.bundleChanged(listener, event, framework.getAcc());
                } catch (Throwable throwable) {
                    fireFrameworkEvent(new FrameworkEvent(FrameworkEvent.ERROR, bundle, throwable));
                }
            }
        }

        if ((event.getType()
                        & (BundleEvent.LAZY_ACTIVATION
                                | BundleEvent.STARTING
                                | BundleEvent.STOPPING))
                == 0) {
            for (final BundleController bundle : bundles) {
                for (final BundleListener listener : bundle.getBundleListeners()) {
                    bundle.getSerialExecutor()
                            .execute(
                                    () -> {
                                        try {
                                            SecurityUtils.bundleChanged(
                                                    listener, event, framework.getAcc());
                                        } catch (Throwable throwable) {
                                            fireFrameworkEvent(
                                                    new FrameworkEvent(
                                                            FrameworkEvent.ERROR,
                                                            bundle,
                                                            throwable));
                                        }
                                    });
                }
            }
        }
    }

    /**
     * Delivers a framework event to the framework listeners of all installed bundles. The method
     * calls each listener on the serial executor of its bundle. If a listener throws and the event
     * is not {@code ERROR}, the method fires a framework {@code ERROR} event.
     *
     * @param event the framework event
     */
    public void fireFrameworkEvent(final FrameworkEvent event) {
        for (final BundleController bundle : installedBundles.values()) {
            for (final FrameworkListener listener : bundle.getFrameworkListeners()) {
                bundle.getSerialExecutor()
                        .execute(
                                () -> {
                                    try {
                                        SecurityUtils.frameworkEvent(
                                                listener, event, framework.getAcc());
                                    } catch (Throwable throwable) {
                                        if (event.getType() != FrameworkEvent.ERROR) {
                                            fireFrameworkEvent(
                                                    new FrameworkEvent(
                                                            FrameworkEvent.ERROR,
                                                            bundle,
                                                            throwable));
                                        }
                                    }
                                });
            }
        }
    }

    /**
     * Delivers a service event to the service listeners of the installed bundles. The method skips
     * a bundle in the {@code UNINSTALLED} state. The method also skips a bundle that does not have
     * {@link ServicePermission#GET} for the service reference. A filter in a service permission can
     * match the properties of the service and of its registering bundle. The method gives the event
     * one time to each listener for all services of the bundle. The other service listeners of the
     * bundle get the event one time, and only if the service reference is assignable to the bundle
     * for one or more class names of the service. Before the delivery, the method calls the event
     * hooks with the bundle contexts of these listeners, also if there are no listeners. A listener
     * gets the event only if the hooks keep its bundle context. The method does not call the event
     * hooks for an event of a service that is registered as a service hook. The caller must not
     * hold the registry lock.
     *
     * @param event the service event
     */
    public void fireServiceEvent(ServiceEvent event) {
        ServiceReference reference = event.getServiceReference();
        Map<BundleController, Set<ServiceListenerWithFilter>> targets =
                findServiceListeners(reference);

        selectByEventHooks(event, targets);

        for (Map.Entry<BundleController, Set<ServiceListenerWithFilter>> target :
                targets.entrySet()) {
            fireServiceEvent(event, target.getValue(), target.getKey());
        }
    }

    /**
     * Finds the service listeners that can get an event of a service, by bundle. The method uses
     * the bundle, permission and assignability checks of {@link #fireServiceEvent(ServiceEvent)}.
     *
     * @param reference the reference of the service
     * @return the listeners of each bundle, in the order of the bundles. The map and the sets are
     *     new and modifiable.
     */
    private Map<BundleController, Set<ServiceListenerWithFilter>> findServiceListeners(
            ServiceReference reference) {
        String[] classes = (String[]) reference.getProperty(Constants.OBJECTCLASS);
        ServicePermission permission = new ServicePermission(reference, ServicePermission.GET);
        Map<BundleController, Set<ServiceListenerWithFilter>> targets = new LinkedHashMap<>();

        for (BundleController bundle : installedBundles.values()) {
            if (bundle.getState() == Bundle.UNINSTALLED) {
                continue;
            }

            if (!bundle.hasPermission(permission)) {
                continue;
            }

            Set<ServiceListenerWithFilter> listeners =
                    new LinkedHashSet<>(bundle.getAllServiceListeners());

            if (isAssignableToAny(reference, bundle, classes)) {
                listeners.addAll(bundle.getServiceListeners());
            }

            targets.put(bundle, listeners);
        }

        return targets;
    }

    /**
     * Calls the event hooks for an event, and removes each listener whose bundle context the hooks
     * remove. The method does nothing for an event of a service that is registered as a service
     * hook. The caller must not hold the registry lock.
     *
     * @param event the service event that the hooks get
     * @param targets the listeners that can get the event, by bundle. The method changes the sets.
     */
    private void selectByEventHooks(
            ServiceEvent event, Map<BundleController, Set<ServiceListenerWithFilter>> targets) {
        ServiceReference reference = event.getServiceReference();
        String[] classes = (String[]) reference.getProperty(Constants.OBJECTCLASS);

        if (isServiceHook(classes)) {
            return;
        }

        Set<BundleContext> distinct = new LinkedHashSet<>();
        for (Set<ServiceListenerWithFilter> listeners : targets.values()) {
            for (ServiceListenerWithFilter listener : listeners) {
                ServiceListenerInfo info = listener.getInfo();
                distinct.add(info.getBundleContext());
            }
        }
        List<BundleContext> contexts = new ArrayList<>(distinct);

        ServiceRegistry registry = framework.getServiceRegistry();
        registry.callEventHooks(event, contexts);

        Set<BundleContext> kept = Collections.newSetFromMap(new IdentityHashMap<>());
        kept.addAll(contexts);
        for (Set<ServiceListenerWithFilter> listeners : targets.values()) {
            listeners.removeIf(listener -> !kept.contains(listener.getInfo().getBundleContext()));
        }
    }

    private static boolean isServiceHook(String[] classes) {
        for (String clazz : classes) {
            if (EventHook.class.getName().equals(clazz)
                    || FindHook.class.getName().equals(clazz)
                    || ListenerHook.class.getName().equals(clazz)) {
                return true;
            }
        }

        return false;
    }

    private static boolean isAssignableToAny(
            ServiceReference reference, Bundle bundle, String[] classes) {
        for (String clazz : classes) {
            if (reference.isAssignableTo(bundle, clazz)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Delivers a service event to the given listeners. The method skips a listener that is removed
     * before its call. If the bundle adds a listener again before its call, the method uses the new
     * registration. If a listener throws, the method fires a framework {@code ERROR} event for the
     * bundle.
     *
     * @param event the service event
     * @param listeners the listeners that receive the event
     * @param bundle the bundle of the listeners
     */
    private void fireServiceEvent(
            ServiceEvent event, Set<ServiceListenerWithFilter> listeners, BundleController bundle) {
        for (final ServiceListenerWithFilter listener : listeners) {
            ServiceListenerWithFilter current = listener.current();
            if (current == null) {
                continue;
            }

            try {
                SecurityUtils.serviceEvent(current, event, framework.getAcc());
            } catch (Throwable throwable) {
                fireFrameworkEvent(new FrameworkEvent(FrameworkEvent.ERROR, bundle, throwable));
            }
        }
    }

    /**
     * Delivers the modification of a service to the service listeners of the installed bundles. The
     * method uses the same bundle, permission and event hook steps as {@link
     * #fireServiceEvent(ServiceEvent)}. The event hooks get one {@link ServiceEvent#MODIFIED}
     * event. After the hooks, the filter of each listener selects {@code MODIFIED}, {@link
     * ServiceEvent#MODIFIED_ENDMATCH} or no event. The caller must not hold the registry lock.
     *
     * @param reference the reference of the modified service
     * @param old the service properties before the modification
     */
    public void fireModifiedServiceEvent(
            ServiceReference reference, Dictionary<String, Object> old) {
        Map<BundleController, Set<ServiceListenerWithFilter>> targets =
                findServiceListeners(reference);
        ServiceEvent event = new ServiceEvent(ServiceEvent.MODIFIED, reference);

        selectByEventHooks(event, targets);

        for (Map.Entry<BundleController, Set<ServiceListenerWithFilter>> target :
                targets.entrySet()) {
            fireModifiedServiceEvent(reference, old, target.getValue(), target.getKey());
        }
    }

    /**
     * Delivers the modification of a service to the given listeners. The method skips a listener
     * that is removed before its call. If the bundle adds a listener again before its call, the
     * method uses the new registration. If a listener throws, the method fires a framework {@code
     * ERROR} event for the bundle.
     *
     * @param reference the reference of the modified service
     * @param old the service properties before the modification
     * @param listeners the listeners that receive the event
     * @param bundle the bundle of the listeners
     */
    protected void fireModifiedServiceEvent(
            ServiceReference reference,
            Dictionary<String, Object> old,
            Set<ServiceListenerWithFilter> listeners,
            Bundle bundle) {
        for (final ServiceListenerWithFilter listener : listeners) {
            ServiceListenerWithFilter current = listener.current();
            if (current == null) {
                continue;
            }

            try {
                SecurityUtils.modifiedServiceEvent(current, reference, old, framework.getAcc());
            } catch (Throwable throwable) {
                fireFrameworkEvent(new FrameworkEvent(FrameworkEvent.ERROR, bundle, throwable));
            }
        }
    }

    /**
     * Takes the read lock of this bundle manager. The method waits until the lock is free.
     *
     * @throws InterruptedException if an interrupt stops the wait
     */
    public void readLock() throws InterruptedException {
        readWriteLock.readLock().lockInterruptibly();
    }

    /** Releases the read lock of this bundle manager. */
    public void readUnlock() {
        readWriteLock.readLock().unlock();
    }

    /**
     * Takes the write lock of this bundle manager. The method waits until the lock is free.
     *
     * @throws InterruptedException if an interrupt stops the wait
     */
    public void writeLock() throws InterruptedException {
        readWriteLock.writeLock().lockInterruptibly();
    }

    /** Releases the write lock of this bundle manager. */
    public void writeUnlock() {
        readWriteLock.writeLock().unlock();
    }

    /** Simple class used as a key to make sure that symbolic name/key combinations are unique */
    private static class NameVersionKey {
        private final String symbolicName;
        private final Version version;

        private NameVersionKey(String symbolicName, Version version) {
            assert symbolicName != null && symbolicName.trim().length() != 0;
            assert version != null;

            this.symbolicName = symbolicName;
            this.version = version;
        }

        public String getSymbolicName() {
            return symbolicName;
        }

        public Version getVersion() {
            return version;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (o == null || getClass() != o.getClass()) {
                return false;
            }

            NameVersionKey that = (NameVersionKey) o;

            //noinspection SimplifiableIfStatement
            if (!symbolicName.equals(that.symbolicName)) {
                return false;
            }
            return version.equals(that.version);
        }

        @Override
        public int hashCode() {
            int result = symbolicName.hashCode();
            result = 31 * result + version.hashCode();
            return result;
        }

        @Override
        public String toString() {
            return "[" + symbolicName + ", " + version + "]";
        }
    }
}
