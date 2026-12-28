// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.BundleException;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.service.startlevel.StartLevel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A runnable that the package admin service submits for a package refresh.
 *
 * <p>The {@link #run()} method computes the graph of the bundles to refresh: the root bundles and
 * each bundle that depends on a bundle of the graph through a wire, a required bundle, or the
 * attachment of a fragment to a host. It stops each active bundle of the graph and removes each
 * uninstalled bundle of the graph. It removes the old generations of each other bundle of the graph
 * and returns the bundle to the {@code INSTALLED} state. It fires an {@code UNRESOLVED} bundle
 * event for each bundle that it unresolved. Then it starts again each bundle that it stopped, and
 * each bundle that waited for lazy activation. It resolves again each host that had an attached
 * fragment of a root bundle and that is still in the {@code INSTALLED} state. Last, it fires a
 * {@code PACKAGES_REFRESHED} framework event from the system bundle.
 */
public class RefreshPackagesRunnable implements Runnable {
    private static final String CLASSNAME = RefreshPackagesRunnable.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASSNAME);
    private static final Comparator<BundleController> HOSTS_FIRST =
            Comparator.comparing(
                    bundle -> !(bundle.getCurrentGeneration() instanceof BundleGeneration));
    private final Papoose framework;
    private final Bundle[] bundles;

    /**
     * Creates a runnable for a package refresh.
     *
     * @param framework the framework that holds the bundles
     * @param bundles the root bundles of the refresh. A {@code null} value makes each uninstalled
     *     bundle that the framework still holds a root bundle, and each bundle that still has an
     *     old generation from an update. The system bundle, an uninstalled bundle that the
     *     framework does not hold, and a bundle of a different framework are never root bundles.
     */
    public RefreshPackagesRunnable(Papoose framework, Bundle[] bundles) {
        assert framework != null;

        this.framework = framework;
        this.bundles = bundles == null ? null : bundles.clone();

        if (LOGGER.isLoggable(Level.CONFIG)) {
            LOGGER.config("framework: " + framework);
            LOGGER.config("bundles#: " + (this.bundles == null ? "all" : this.bundles.length));
        }
    }

    /**
     * Refreshes the packages of the graph of the root bundles.
     *
     * <p>The method holds the write lock of the bundle manager while it computes the graph, and
     * while it removes and unresolves the bundles of the graph. It does not hold that lock while it
     * stops and starts bundles. Stops and starts go through the start manager of the framework.
     * Stops use {@link Bundle#STOP_TRANSIENT} and starts use {@link Bundle#START_TRANSIENT}. The
     * autostart setting of an active bundle does not change. A bundle that waited for lazy
     * activation starts again with {@link Bundle#START_ACTIVATION_POLICY}.
     *
     * <p>If the Start Level service is registered, the method stops the bundles in descending order
     * of bundle start level and starts them in ascending order. For the same start level, the order
     * is the order of bundle id.
     *
     * <p>The method removes and unresolves each bundle of the graph whose current generation is a
     * bundle generation before the other bundles of the graph. When the method removes the old
     * generation of a fragment, that generation has no host. After the write lock is free again,
     * and before the restarts, the method fires an {@code UNRESOLVED} bundle event for each bundle
     * of the graph that was not uninstalled and had a generation that was not in the {@code
     * INSTALLED} state. A bundle for which the removal or the unresolve fails gets no {@code
     * UNRESOLVED} event. A bundle that still has a generation that is not in the {@code INSTALLED}
     * state after the unresolve, for example a fragment that is still attached to a host, gets no
     * {@code UNRESOLVED} event.
     *
     * <p>After the restarts, the method resolves again each host of the graph that had an attached
     * fragment of a root bundle, that is not uninstalled and that is in the {@code INSTALLED}
     * state. Then the remaining fragments attach to the host again.
     *
     * <p>A failure for one bundle gives a framework {@code ERROR} event from that bundle, and the
     * refresh continues. An interrupt of the wait for the lock gives a framework {@code ERROR}
     * event from the system bundle and ends the refresh without a {@code PACKAGES_REFRESHED} event.
     */
    @Override
    public void run() {
        BundleManager manager = framework.getBundleManager();
        List<BundleController> graph = new ArrayList<>();
        List<Restart> restarts = new ArrayList<>();
        List<BundleController> hosts = new ArrayList<>();

        if (!writeLock(manager)) {
            return;
        }
        try {
            Set<Bundle> roots = collectRoots(manager);
            Set<Bundle> closure = searchz(roots);

            for (Bundle bundle : closure) {
                BundleController bundleController = (BundleController) bundle;
                graph.add(bundleController);

                Restart restart = recordRestart(bundleController);
                if (restart != null) {
                    restarts.add(restart);
                }
                if (hasRootFragment(bundleController, roots)) {
                    hosts.add(bundleController);
                }
            }
        } finally {
            manager.writeUnlock();
        }

        graph.sort(HOSTS_FIRST);

        assignStartLevels(restarts);
        Collections.sort(restarts, Restart.ORDER);

        for (int i = restarts.size() - 1; i >= 0; i--) {
            Restart restart = restarts.get(i);
            if (restart.stop) {
                try {
                    framework.requestStop(restart.generation, Bundle.STOP_TRANSIENT);
                } catch (BundleException | RuntimeException e) {
                    fireError(manager, restart.bundle, e);
                }
            }
        }

        if (!writeLock(manager)) {
            return;
        }
        List<BundleController> unresolved = new ArrayList<>();
        try {
            for (BundleController bundleController : graph) {
                if (isResolved(bundleController)) {
                    unresolved.add(bundleController);
                }
            }

            for (BundleController bundleController : graph) {
                try {
                    if (bundleController.getState() == Bundle.UNINSTALLED) {
                        manager.removeUninstalled(bundleController);
                    } else {
                        manager.removeStaleGenerations(bundleController);
                        manager.unresolve(bundleController);
                    }
                } catch (BundleException | RuntimeException e) {
                    unresolved.remove(bundleController);
                    fireError(manager, bundleController, e);
                }
            }

            unresolved.removeIf(RefreshPackagesRunnable::isResolved);
        } finally {
            manager.writeUnlock();
        }

        for (BundleController bundleController : unresolved) {
            manager.fireBundleEvent(new BundleEvent(BundleEvent.UNRESOLVED, bundleController));
        }

        for (Restart restart : restarts) {
            Generation generation = restart.bundle.getCurrentGeneration();
            if (generation.getState() == Bundle.UNINSTALLED
                    || !(generation instanceof BundleGeneration)) {
                continue;
            }

            try {
                framework.requestStart((BundleGeneration) generation, restart.startOptions);
            } catch (BundleException | RuntimeException e) {
                fireError(manager, restart.bundle, e);
            }
        }

        for (BundleController host : hosts) {
            if (host.getState() != Bundle.INSTALLED) {
                continue;
            }

            try {
                manager.resolve(host);
            } catch (RuntimeException e) {
                fireError(manager, host, e);
            }
        }

        BundleController systemBundle = manager.getBundle(0);
        manager.fireFrameworkEvent(
                new FrameworkEvent(FrameworkEvent.PACKAGES_REFRESHED, systemBundle, null));
    }

    /**
     * Returns whether the current generation of a bundle is a bundle generation with an attached
     * fragment of a root bundle.
     */
    private static boolean hasRootFragment(BundleController bundleController, Set<Bundle> roots) {
        Generation generation = bundleController.getCurrentGeneration();
        if (!(generation instanceof BundleGeneration)) {
            return false;
        }

        for (FragmentGeneration fragment : ((BundleGeneration) generation).getFragments()) {
            if (roots.contains(fragment.getBundleController())) {
                return true;
            }
        }

        return false;
    }

    /**
     * Returns whether a bundle is not uninstalled and has a generation that is not in the {@code
     * INSTALLED} state.
     */
    private static boolean isResolved(BundleController bundleController) {
        if (bundleController.getState() == Bundle.UNINSTALLED) {
            return false;
        }

        for (Generation generation : bundleController.getGenerations().values()) {
            if (generation.getState() != Bundle.INSTALLED) {
                return true;
            }
        }

        return false;
    }

    /**
     * Returns the set of bundles that {@link #run()} processes. The result holds the given bundles
     * and each installed bundle, except the system bundle, that has a generation with a wire to a
     * generation of a bundle in the result, or that requires a generation of a bundle in the
     * result. The result also holds each host that has a generation with an attached fragment of a
     * bundle in the result, and each fragment that has a generation attached to a host of a bundle
     * in the result. The caller holds the write lock of the bundle manager.
     *
     * @param bundles the root bundles
     * @return the root bundles and the bundles that depend on them, directly or indirectly
     */
    protected Set<Bundle> searchz(Set<Bundle> bundles) {
        BundleController[] installed = framework.getBundleManager().getBundles();
        Set<Bundle> result = new HashSet<>(bundles);

        boolean added = true;
        while (added) {
            added = false;
            for (BundleController candidate : installed) {
                if (candidate.getBundleId() == 0 || result.contains(candidate)) {
                    continue;
                }
                if (dependsOn(candidate, result)) {
                    result.add(candidate);
                    added = true;
                }
            }
        }

        return result;
    }

    private Set<Bundle> collectRoots(BundleManager manager) {
        Set<Bundle> roots = new HashSet<>();

        if (bundles == null) {
            for (BundleController bundleController : manager.getBundles()) {
                if (bundleController.getBundleId() == 0) {
                    continue;
                }
                if (bundleController.getState() == Bundle.UNINSTALLED
                        || bundleController.getGenerations().size() > 1) {
                    roots.add(bundleController);
                }
            }
            return roots;
        }

        for (Bundle bundle : bundles) {
            if (!(bundle instanceof BundleController)) {
                LOGGER.warning("Bundle does not belong to the Papoose framework");
                continue;
            }

            BundleController bundleController = (BundleController) bundle;
            long bundleId = bundleController.getBundleId();
            if (bundleController.getFramework() == framework
                    && bundleId != 0
                    && manager.getBundle(bundleId) == bundleController) {
                roots.add(bundleController);
            }
        }

        return roots;
    }

    private static boolean dependsOn(BundleController candidate, Set<Bundle> bundles) {
        for (Generation generation : candidate.getGenerations().values()) {
            if (generation instanceof FragmentGeneration) {
                for (BundleGeneration host : ((FragmentGeneration) generation).getHosts()) {
                    if (bundles.contains(host.getBundleController())) {
                        return true;
                    }
                }
                continue;
            }
            if (!(generation instanceof BundleGeneration)) {
                continue;
            }

            BundleGeneration bundleGeneration = (BundleGeneration) generation;
            BundleClassLoader classLoader = bundleGeneration.getClassLoader();
            if (classLoader != null) {
                for (Wire wire : classLoader.getWires()) {
                    BundleController exporter = wire.getBundleGeneration().getBundleController();
                    if (bundles.contains(exporter)) {
                        return true;
                    }
                }
            }

            for (BundleGeneration required : bundleGeneration.getRequiredBundles()) {
                if (bundles.contains(required.getBundleController())) {
                    return true;
                }
            }

            for (FragmentGeneration fragment : bundleGeneration.getFragments()) {
                if (bundles.contains(fragment.getBundleController())) {
                    return true;
                }
            }
        }

        return false;
    }

    private static Restart recordRestart(BundleController bundleController) {
        Generation generation = bundleController.getCurrentGeneration();
        if (!(generation instanceof BundleGeneration)) {
            return null;
        }

        BundleGeneration bundleGeneration = (BundleGeneration) generation;
        int state = bundleGeneration.getState();
        if (state == Bundle.ACTIVE) {
            return new Restart(bundleController, bundleGeneration, true, Bundle.START_TRANSIENT);
        }

        // A bundle that waits for lazy activation is in the STARTING state with a lazy policy.
        boolean lazy =
                bundleGeneration
                        .getArchiveStore()
                        .getLazyActivationDescription()
                        .isLazyActivation();
        if (state == Bundle.STARTING && lazy) {
            return new Restart(
                    bundleController,
                    bundleGeneration,
                    false,
                    Bundle.START_TRANSIENT | Bundle.START_ACTIVATION_POLICY);
        }

        return null;
    }

    private void assignStartLevels(List<Restart> restarts) {
        BundleContext context = framework.getSystemBundleContext();
        ServiceReference reference = context.getServiceReference(StartLevel.class.getName());
        if (reference == null) {
            return;
        }

        try {
            StartLevel startLevel = (StartLevel) context.getService(reference);
            if (startLevel == null) {
                return;
            }

            for (Restart restart : restarts) {
                try {
                    restart.startLevel = startLevel.getBundleStartLevel(restart.bundle);
                } catch (IllegalArgumentException e) {
                    // The bundle is uninstalled and has no start level. The restart keeps level 1.
                    LOGGER.log(Level.FINE, "Bundle has no start level", e);
                }
            }
        } finally {
            context.ungetService(reference);
        }
    }

    private boolean writeLock(BundleManager manager) {
        try {
            manager.writeLock();
            return true;
        } catch (InterruptedException ie) {
            BundleController systemBundle = manager.getBundle(0);
            manager.fireFrameworkEvent(new FrameworkEvent(FrameworkEvent.ERROR, systemBundle, ie));
            LOGGER.log(Level.WARNING, "Wait for write lock interrupted", ie);
            return false;
        }
    }

    private static void fireError(BundleManager manager, Bundle bundle, Exception exception) {
        LOGGER.log(Level.WARNING, "Unable to refresh bundle " + bundle, exception);
        manager.fireFrameworkEvent(new FrameworkEvent(FrameworkEvent.ERROR, bundle, exception));
    }

    private static final class Restart {
        private static final Comparator<Restart> ORDER =
                (a, b) -> {
                    int byLevel = Integer.compare(a.startLevel, b.startLevel);
                    if (byLevel != 0) {
                        return byLevel;
                    }
                    return Long.compare(a.bundle.getBundleId(), b.bundle.getBundleId());
                };

        private final BundleController bundle;
        private final BundleGeneration generation;
        private final boolean stop;
        private final int startOptions;
        private int startLevel = 1;

        private Restart(
                BundleController bundle,
                BundleGeneration generation,
                boolean stop,
                int startOptions) {
            this.bundle = bundle;
            this.generation = generation;
            this.stop = stop;
            this.startOptions = startOptions;
        }
    }
}
