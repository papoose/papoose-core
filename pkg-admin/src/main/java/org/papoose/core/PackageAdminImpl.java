// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.AdminPermission;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.PackagePermission;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.Version;
import org.osgi.service.packageadmin.ExportedPackage;
import org.osgi.service.packageadmin.PackageAdmin;
import org.osgi.service.packageadmin.RequiredBundle;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.util.ResolverUtils;

import java.security.AccessController;
import java.security.PrivilegedAction;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Implements the OSGi package admin service. */
public class PackageAdminImpl implements PackageAdmin {
    private static final String CLASS_NAME = PackageAdminImpl.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private static final int RESOLVED_STATES =
            Bundle.RESOLVED | Bundle.STARTING | Bundle.ACTIVE | Bundle.STOPPING;
    private volatile Papoose framework;
    private volatile ServiceRegistration serviceRegistration;

    /**
     * Starts the service for a framework.
     *
     * <p>This method registers this object as a {@link PackageAdmin} service with the system bundle
     * context.
     *
     * @param framework the framework that the service belongs to
     */
    public void start(Papoose framework) {
        this.framework = framework;

        BundleContext context = framework.getSystemBundleContext();

        this.serviceRegistration =
                context.registerService(PackageAdmin.class.getName(), this, null);
    }

    /**
     * Stops the service.
     *
     * <p>This method unregisters the service and clears the reference to the framework.
     */
    public void stop() {
        serviceRegistration.unregister();

        serviceRegistration = null;
        framework = null;
    }

    /**
     * Gets the exported packages for the specified bundle.
     *
     * <p>The implementation checks to make sure that the bundle belongs to the same framework
     * instance as the one that this package admin service belongs to. If not, it returns null. It
     * also returns null for an uninstalled bundle that the framework no longer holds.
     *
     * <p>The result has one entry for each package that each resolved generation of the bundle
     * exports. An old generation of an updated bundle and a generation of an uninstalled bundle
     * that other bundles still use give entries that are removal pending. The result does not
     * include a package for which the exporting bundle does not have {@code
     * PackagePermission[<package>, EXPORTONLY]}, or a package that the generation imports from a
     * different generation in place of its own export.
     *
     * @param bundle The bundle whose exported packages are to be returned, or null if all exported
     *     packages are to be returned. If the specified bundle is the system bundle (that is, the
     *     bundle with id zero), this method returns all the packages known to be exported by the
     *     system bundle. This will include the package specified by the <code>
     *     org.osgi.framework.system.packages</code> system property as well as any other package
     *     exported by the framework implementation.
     * @return An array of exported packages, null if the specified bundle has no exported packages,
     *     or null if the bundle does not belong to the same framework instance.
     */
    public ExportedPackage[] getExportedPackages(Bundle bundle) {
        Set<BundleController> collectedBundles = new HashSet<>();
        Set<ExportedPackageImpl> collectedExports = new HashSet<>();

        try {
            readLock();

            if (bundle == null) {
                for (Bundle b : framework.getBundleManager().getBundles()) {
                    collectedBundles.add((BundleController) b);
                    if (LOGGER.isLoggable(Level.FINEST)) {
                        LOGGER.finest("Added bundle " + b);
                    }
                }
            } else if (bundle instanceof BundleController) {
                BundleController bundleController = (BundleController) bundle;
                if (bundleController.getFramework() == framework) {
                    BundleManager manager = framework.getBundleManager();
                    long bundleId = bundleController.getBundleId();

                    // The framework does not hold an uninstalled bundle that no bundle uses.
                    if (manager.getBundle(bundleId) == bundleController) {
                        collectedBundles.add(bundleController);
                        if (LOGGER.isLoggable(Level.FINEST)) {
                            LOGGER.finest("Added bundle " + bundleController);
                        }
                    }
                } else {
                    LOGGER.warning("Bundle does not belong to this framework instance");
                }
            } else {
                LOGGER.warning("Bundle does not belong to the Papoose framework");
            }

            for (BundleController bundleController : collectedBundles) {
                collectExports(bundleController, null, collectedExports);
            }
        } catch (InterruptedException ie) {
            LOGGER.log(
                    Level.WARNING,
                    "Interrupted while waiting for a read lock on bundle manager",
                    ie);
            Thread.currentThread().interrupt();
        } finally {
            readUnlock();
        }

        int numExports = collectedExports.size();
        ExportedPackage[] result =
                (numExports == 0
                        ? null
                        : collectedExports.toArray(new ExportedPackage[numExports]));

        return result;
    }

    /**
     * Gets the exported packages with a name. The result has one entry for each resolved generation
     * that exports the package. It does not include an export that the generation replaced with an
     * import from a different generation.
     *
     * @param targetPackageName the name of the package
     * @return the exported packages, or {@code null} if no resolved generation exports the package
     */
    public ExportedPackage[] getExportedPackages(String targetPackageName) {
        Set<ExportedPackageImpl> collectedExports = new HashSet<>();

        try {
            readLock();

            for (BundleController bundleController : framework.getBundleManager().getBundles()) {
                collectExports(bundleController, targetPackageName, collectedExports);
            }
        } catch (InterruptedException ie) {
            LOGGER.log(
                    Level.WARNING,
                    "Interrupted while waiting for a read lock on bundle manager",
                    ie);
            Thread.currentThread().interrupt();
        } finally {
            readUnlock();
        }

        int numExports = collectedExports.size();
        ExportedPackage[] result =
                (numExports == 0
                        ? null
                        : collectedExports.toArray(new ExportedPackage[numExports]));

        return result;
    }

    /**
     * Gets the exported package with a name and the highest version. The method examines the same
     * exports as {@link #getExportedPackages(String)}.
     *
     * @param targetPackageName the name of the package
     * @return the exported package, or {@code null} if no resolved generation exports the package
     */
    public ExportedPackage getExportedPackage(String targetPackageName) {
        ExportedPackageImpl result = null;
        List<ExportedPackageImpl> candidates = new ArrayList<>();

        try {
            readLock();

            for (BundleController bundleController : framework.getBundleManager().getBundles()) {
                collectExports(bundleController, targetPackageName, candidates);
            }
        } catch (InterruptedException ie) {
            LOGGER.log(
                    Level.WARNING,
                    "Interrupted while waiting for a read lock on bundle manager",
                    ie);
            Thread.currentThread().interrupt();
        } finally {
            readUnlock();
        }

        for (ExportedPackageImpl candidate : candidates) {
            if (result == null || result.compareTo(candidate) < 0) {
                result = candidate;
            }
        }

        return result;
    }

    /** {@inheritDoc} */
    public void refreshPackages(Bundle[] bundles) {
        SecurityManager sm = System.getSecurityManager();
        if (sm != null) {
            sm.checkPermission(
                    new AdminPermission(
                            framework.getBundleManager().getBundle(0), AdminPermission.RESOLVE));
        }

        Bundle[] roots = bundles == null ? null : bundles.clone();
        if (roots != null) {
            for (Bundle root : roots) {
                if (!isOwnBundle(root)) {
                    throw new IllegalArgumentException(
                            "Bundle was not created by this framework instance: " + root);
                }
            }
        }

        framework.getExecutorService().submit(new RefreshPackagesRunnable(framework, roots));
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
    private boolean isOwnBundle(Bundle bundle) {
        if (bundle == null) {
            return false;
        }

        if (bundle instanceof BundleController) {
            return ((BundleController) bundle).getFramework() == framework;
        }

        PrivilegedAction<BundleContext> action = bundle::getBundleContext;
        BundleContext context = AccessController.doPrivileged(action);

        return context != null && context.getBundle() == framework.getBundleManager().getBundle(0);
    }

    /**
     * {@inheritDoc} Developer's note: This method will not attempt to refresh any extra bundles
     * that are not specified by the caller.
     */
    public boolean resolveBundles(Bundle[] bundles) {
        SecurityManager sm = System.getSecurityManager();
        if (sm != null) {
            sm.checkPermission(
                    new AdminPermission(
                            framework.getBundleManager().getBundle(0), AdminPermission.RESOLVE));
        }

        BundleManager manager = framework.getBundleManager();
        Set<BundleController> bundleControllers = new HashSet<>();

        if (bundles == null) {
            bundles = manager.getBundles();
        }

        for (Bundle bundle : bundles) {
            if (bundle instanceof BundleController) {
                BundleController bundleController = (BundleController) bundle;
                if (bundleController.getFramework() == framework) {
                    bundleControllers.add(bundleController);
                } else {
                    LOGGER.warning("Bundle does not belong to this framework instance");
                }
            } else {
                LOGGER.warning("Bundle does not belong to the Papoose framework");
            }
        }

        for (BundleController bundleController : bundleControllers) {
            if (bundleController.getState() == Bundle.INSTALLED) {
                if (LOGGER.isLoggable(Level.FINEST)) {
                    LOGGER.finest("Resolving " + bundleController);
                }
                manager.resolve(bundleController);
            } else {
                if (LOGGER.isLoggable(Level.FINEST)) {
                    LOGGER.finest("Already resolved or uninstalled " + bundleController);
                }
            }
        }

        for (BundleController bundleController : bundleControllers) {
            if (bundleController.getState() == Bundle.INSTALLED) {
                if (LOGGER.isLoggable(Level.FINEST)) {
                    LOGGER.finest("Not resolved " + bundleController);
                }
                return false;
            }
        }

        return true;
    }

    /** {@inheritDoc} */
    public RequiredBundle[] getRequiredBundles(String symbolicName) {
        Bundle[] bundles = framework.getBundleManager().getBundles();

        Map<BundleGeneration, Set<BundleGeneration>> requiring = new HashMap<>();

        for (Bundle bundle : bundles) {
            BundleController bundleController = (BundleController) bundle;

            Generation currentGeneration = bundleController.getCurrentGeneration();
            if (currentGeneration instanceof BundleGeneration
                    && (currentGeneration.getState() & RESOLVED_STATES) != 0) {
                BundleGeneration resolvedGeneration = (BundleGeneration) currentGeneration;
                String resolvedName = resolvedGeneration.getSymbolicName();
                if (resolvedName != null
                        && (symbolicName == null || resolvedName.equals(symbolicName))) {
                    requiring.putIfAbsent(resolvedGeneration, new HashSet<>());
                }
            }

            for (Generation generation : bundleController.getGenerations().values()) {
                if (generation instanceof BundleGeneration) {
                    BundleGeneration requiringGeneration = (BundleGeneration) generation;

                    if (LOGGER.isLoggable(Level.FINEST)
                            && !requiringGeneration.getRequiredBundles().isEmpty()) {
                        LOGGER.finest("Found bundle with required wirings " + generation);
                    }

                    for (BundleGeneration requiredGeneration :
                            requiringGeneration.getRequiredBundles()) {
                        if (symbolicName == null
                                || requiredGeneration.getSymbolicName().equals(symbolicName)) {
                            Set<BundleGeneration> set = requiring.get(requiredGeneration);
                            if (set == null) {
                                requiring.put(requiredGeneration, set = new HashSet<>());
                            }
                            set.add(requiringGeneration);
                        }
                    }
                }
            }
        }

        List<RequiredBundle> list = new ArrayList<>();
        for (Map.Entry<BundleGeneration, Set<BundleGeneration>> requiringEntry :
                requiring.entrySet()) {
            BundleGeneration requiredGeneration = requiringEntry.getKey();
            Set<BundleGeneration> set = requiringEntry.getValue();
            Set<BundleController> bundleControllers = new HashSet<>();

            for (BundleGeneration bundleGeneration : set) {
                bundleControllers.add(bundleGeneration.getBundleController());
            }

            RequiredBundleImpl rb =
                    new RequiredBundleImpl(
                            requiredGeneration.getSymbolicName(),
                            requiredGeneration.getVersion(),
                            requiredGeneration.getBundleController(),
                            bundleControllers.toArray(new Bundle[bundleControllers.size()]));

            list.add(rb);
        }

        RequiredBundle[] result =
                list.isEmpty() ? null : list.toArray(new RequiredBundle[list.size()]);

        return result;
    }

    /** {@inheritDoc} */
    public Bundle[] getBundles(String symbolicName, String versionRange) {
        if (symbolicName == null) {
            throw new IllegalArgumentException("symbolicName cannot be null");
        }

        VersionRange range;
        if (versionRange != null) {
            try {
                range = VersionRange.parseVersionRange(versionRange);
            } catch (IllegalArgumentException e) {
                range = VersionRange.DEFAULT_VERSION_RANGE;
                LOGGER.log(Level.WARNING, "Error parsing version range ", e);
            }
        } else {
            range = VersionRange.DEFAULT_VERSION_RANGE;
        }

        Bundle[] bundles = framework.getBundleManager().getBundles();

        SortedSet<Generation> sortedSet =
                new TreeSet<>((o1, o2) -> o2.getVersion().compareTo(o1.getVersion()));

        for (Bundle bundle : bundles) {
            BundleController bundleController = (BundleController) bundle;

            for (Generation generation : bundleController.getGenerations().values()) {
                if (symbolicName.equals(generation.getSymbolicName())
                        && range.includes(generation.getVersion())) {
                    sortedSet.add(generation);
                    if (LOGGER.isLoggable(Level.FINEST)) {
                        LOGGER.finest("Added bundle generation " + generation);
                    }
                }
            }
        }

        List<Bundle> list = new ArrayList<>();
        for (Generation generation : sortedSet) {
            BundleController bundleController = generation.getBundleController();
            if (!list.contains(bundleController)) {
                list.add(bundleController);
            }
        }

        Bundle[] result = list.isEmpty() ? null : list.toArray(new Bundle[list.size()]);

        return result;
    }

    /** {@inheritDoc} */
    public Bundle[] getFragments(Bundle bundle) {
        Bundle[] result = null;
        if (bundle instanceof BundleController) {
            BundleController bundleController = (BundleController) bundle;
            if (bundleController.getFramework() == framework) {
                Generation generation = bundleController.getCurrentGeneration();
                if (generation instanceof BundleGeneration) {
                    List<FragmentGeneration> fragmentList =
                            ((BundleGeneration) generation).getFragments();
                    if (fragmentList != null && fragmentList.size() > 0) {
                        Set<BundleController> fragmentBundles = new HashSet<>();
                        for (FragmentGeneration fragment : fragmentList) {
                            fragmentBundles.add(fragment.getBundleController());
                        }

                        result = fragmentBundles.toArray(new Bundle[fragmentBundles.size()]);
                    }
                }
            } else {
                LOGGER.warning("Bundle does not belong to this framework instance");
            }
        } else {
            LOGGER.warning("Bundle does not belong to the Papoose framework");
        }

        return result;
    }

    /**
     * Returns the host bundles of a fragment bundle. The method reads only the current generation
     * of the fragment bundle. The old generation of an updated fragment stays attached to its hosts
     * until a refresh, but the method does not return those hosts.
     *
     * @param bundle the fragment bundle
     * @return the host bundles of the current generation, or {@code null} if the bundle is not a
     *     fragment, has no host, or does not belong to this framework instance
     */
    public Bundle[] getHosts(Bundle bundle) {
        Bundle[] result = null;
        if (bundle instanceof BundleController) {
            BundleController fragmentBundle = (BundleController) bundle;
            if (fragmentBundle.getFramework() == framework) {
                Set<BundleController> hosts = new HashSet<>();

                Generation generation = fragmentBundle.getCurrentGeneration();
                if (generation instanceof FragmentGeneration) {
                    for (BundleGeneration host : ((FragmentGeneration) generation).getHosts()) {
                        hosts.add(host.getBundleController());
                    }
                }
                if (!hosts.isEmpty()) {
                    result = hosts.toArray(new Bundle[hosts.size()]);
                }
            } else {
                LOGGER.warning("Bundle does not belong to this framework instance");
            }
        } else {
            LOGGER.warning("Bundle does not belong to the Papoose framework");
        }

        return result;
    }

    /** {@inheritDoc} */
    @SuppressWarnings("rawtypes")
    public Bundle getBundle(Class clazz) {
        Bundle result = null;
        ClassLoader classLoader = clazz.getClassLoader();
        if (classLoader instanceof BundleClassLoader) {
            BundleClassLoader bundleClassLoader = (BundleClassLoader) classLoader;
            BundleGeneration generation = bundleClassLoader.getBundleGeneration();
            BundleController controller = generation.getBundleController();
            if (controller.getFramework() == framework) {
                result = controller;
            } else {
                LOGGER.warning("Class' class loader does not belong to this framework instance");
            }
        } else {
            LOGGER.warning("Class was not loaded by the Papoose framework");
        }

        return result;
    }

    /** {@inheritDoc} */
    public int getBundleType(Bundle bundle) {
        int result = 0;

        if (bundle instanceof BundleController) {
            if (((BundleController) bundle).getCurrentGeneration() instanceof FragmentGeneration) {
                result = BUNDLE_TYPE_FRAGMENT;
            }
        }

        return result;
    }

    /**
     * Adds the exported packages of each resolved generation of a bundle to a collection. The
     * exports of a generation include the exports that its attached fragments add, see {@link
     * ResolverUtils#collectFragmentExports(BundleGeneration, List)}. The method skips a package for
     * which the generation does not have {@code PackagePermission[<package>, EXPORTONLY]}, and a
     * package that the generation imports from a different generation. The caller holds the read
     * lock of the bundle manager.
     *
     * @param bundleController the bundle
     * @param targetPackageName the name of the package to add, or {@code null} for all packages
     * @param exports the collection that receives the exported packages
     */
    private void collectExports(
            BundleController bundleController,
            String targetPackageName,
            Collection<ExportedPackageImpl> exports) {
        BundleManager manager = framework.getBundleManager();

        for (Generation generation : bundleController.getGenerations().values()) {
            if (!(generation instanceof BundleGeneration)) {
                continue;
            }

            BundleGeneration bundleGeneration = (BundleGeneration) generation;
            BundleClassLoader classLoader = bundleGeneration.getClassLoader();
            if (classLoader == null) {
                if (LOGGER.isLoggable(Level.FINEST)) {
                    LOGGER.finest("Bundle generation " + bundleGeneration + " is not resolved");
                }
                continue;
            }

            if (LOGGER.isLoggable(Level.FINEST)) {
                LOGGER.finest("Searching bundle generation " + bundleGeneration);
            }

            Set<String> substituted = new HashSet<>();
            for (Wire wire : classLoader.getWires()) {
                if (wire.getBundleGeneration() != bundleGeneration) {
                    substituted.add(wire.getPackageName());
                }
            }

            List<ExportDescription> descriptions =
                    new ArrayList<>(bundleGeneration.getArchiveStore().getExportDescriptions());
            descriptions.addAll(
                    ResolverUtils.collectFragmentExports(
                            bundleGeneration, bundleGeneration.getFragments()));

            for (ExportDescription export : descriptions) {
                Version version = (Version) export.getParameters().get(Constants.VERSION_ATTRIBUTE);

                for (String packageName : export.getPackageNames()) {
                    if (targetPackageName != null && !targetPackageName.equals(packageName)) {
                        continue;
                    }
                    if (substituted.contains(packageName)) {
                        continue;
                    }

                    PackagePermission permission =
                            new PackagePermission(packageName, PackagePermission.EXPORTONLY);
                    if (!bundleGeneration.hasPermission(permission)) {
                        continue;
                    }

                    ExportedPackageImpl exportedPackage =
                            new ExportedPackageImpl(
                                    manager, bundleGeneration, packageName, version);
                    exports.add(exportedPackage);
                }
            }
        }
    }

    /**
     * Returns the bundles that are wired to a package of an exporting generation. A bundle is wired
     * to the package if one of its generations, other than the exporting generation, has a class
     * loader with a wire for the package to the exporting generation, or requires the exporting
     * generation through {@code Require-Bundle}. The method takes the read lock of the bundle
     * manager.
     *
     * @param manager the bundle manager
     * @param exporter the exporting generation
     * @param packageName the name of the package
     * @return a new array of the wired bundles. The array is empty if no bundle is wired, or if an
     *     interrupt stops the wait for the read lock.
     */
    static Bundle[] collectImportingBundles(
            BundleManager manager, BundleGeneration exporter, String packageName) {
        Set<BundleController> importers = new HashSet<>();

        try {
            manager.readLock();
        } catch (InterruptedException ie) {
            LOGGER.log(
                    Level.WARNING,
                    "Interrupted while waiting for a read lock on bundle manager",
                    ie);
            Thread.currentThread().interrupt();
            return new Bundle[0];
        }

        try {
            for (BundleController controller : manager.getBundles()) {
                for (Generation generation : controller.getGenerations().values()) {
                    if (generation != exporter
                            && generation instanceof BundleGeneration
                            && isWired((BundleGeneration) generation, exporter, packageName)) {
                        importers.add(controller);
                    }
                }
            }
        } finally {
            manager.readUnlock();
        }

        return importers.toArray(new Bundle[importers.size()]);
    }

    private static boolean isWired(
            BundleGeneration generation, BundleGeneration exporter, String packageName) {
        if (generation.getRequiredBundles().contains(exporter)) {
            return true;
        }

        BundleClassLoader classLoader = generation.getClassLoader();
        if (classLoader == null) {
            return false;
        }

        for (Wire wire : classLoader.getWires()) {
            if (wire.getBundleGeneration() == exporter
                    && packageName.equals(wire.getPackageName())) {
                return true;
            }
        }

        return false;
    }

    private void readLock() throws InterruptedException {
        framework.getBundleManager().readLock();
    }

    private void readUnlock() {
        framework.getBundleManager().readUnlock();
    }
}
