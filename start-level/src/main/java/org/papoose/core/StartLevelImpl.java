// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.AdminPermission;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.BundleException;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.SynchronousBundleListener;
import org.osgi.service.startlevel.StartLevel;
import org.papoose.core.spi.StartLevelStore;
import org.papoose.core.spi.StartManager;
import org.papoose.core.util.SecurityUtils;
import org.papoose.core.util.SerialExecutor;

import java.security.AccessController;
import java.security.PrivilegedAction;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Implements the OSGi start level service.
 *
 * <p>This class also implements the start manager of the framework and a synchronous bundle
 * listener.
 */
public class StartLevelImpl implements StartManager, StartLevel, SynchronousBundleListener {
    private final Object lock = new Object();
    private volatile Papoose framework;
    private volatile StartManager savedStartManager;
    private volatile SerialExecutor serialExecutor;
    private volatile StartLevelStore store;
    private volatile ServiceRegistration serviceRegistration;
    private volatile int startLevel = 0;

    /**
     * Starts the service for a framework.
     *
     * <p>This method saves the start manager of the framework. Then it gives the framework a start
     * manager that sends each start and stop request to this object. That start manager changes the
     * active start level in the calling thread, so a framework start or stop returns after the
     * bundles start or stop. A change to a level above 0 through that start manager fires no
     * framework {@code STARTLEVEL_CHANGED} event. If the system bundle context has a {@link
     * StartLevelStore} service, this method uses that service as the store. Otherwise it uses a new
     * {@link DefaultStartLevelStore}. This method starts the store, adds this object as a bundle
     * listener, and registers this object as a {@link StartLevel} service.
     *
     * @param framework the framework that the service belongs to
     */
    public void start(Papoose framework) {
        this.framework = framework;

        savedStartManager = framework.getStartManager();
        framework.setStartManager(new FrameworkStartManager());

        this.serialExecutor = new SerialExecutor(framework.getExecutorService());

        BundleContext systemBundleContext = framework.getSystemBundleContext();

        ServiceReference reference =
                systemBundleContext.getServiceReference(StartLevelStore.class.getName());
        if (reference != null) {
            this.store = (StartLevelStore) systemBundleContext.getService(reference);
        } else {
            this.store = new DefaultStartLevelStore();
        }

        store.start(framework);

        // A framework thread can have the access control context of a bundle.
        PrivilegedAction<Void> addListener =
                () -> {
                    systemBundleContext.addBundleListener(this);
                    return null;
                };
        AccessController.doPrivileged(addListener);

        this.serviceRegistration =
                systemBundleContext.registerService(StartLevel.class.getName(), this, null);
    }

    /**
     * Stops the service.
     *
     * <p>This method unregisters the service, removes this object as a bundle listener, and stops
     * the store. It sets the start manager of the framework back to the start manager that {@link
     * #start(Papoose)} saved.
     */
    public void stop() {
        serviceRegistration.unregister();

        BundleContext systemBundleContext = framework.getSystemBundleContext();

        // A framework thread can have the access control context of a bundle.
        PrivilegedAction<Void> removeListener =
                () -> {
                    systemBundleContext.removeBundleListener(this);
                    return null;
                };
        AccessController.doPrivileged(removeListener);

        store.stop();

        framework.setStartManager(savedStartManager);

        savedStartManager = null;
        serviceRegistration = null;
        store = null;
        framework = null;
    }

    /**
     * Starts a bundle if the active start level is at or above the start level of the bundle.
     * Otherwise, the method records the autostart setting for {@code options}, and a later increase
     * of the active start level starts the bundle.
     *
     * @param bundle the bundle generation to start
     * @param options the options of {@link Bundle#start(int)}
     * @throws BundleException if the start level of the bundle is not met and {@code options} has
     *     {@link Bundle#START_TRANSIENT}, or if the bundle manager cannot start the bundle
     */
    @Override
    public void start(BundleGeneration bundle, int options) throws BundleException {
        synchronized (lock) {
            BundleController bundleController = bundle.getBundleController();

            if (startLevel < readBundleStartLevel(bundleController)) {
                if ((options & Bundle.START_TRANSIENT) != 0) {
                    throw new BundleException("The start level of the bundle is not met");
                }

                bundleController.recordAutostart(options);
                return;
            }

            BundleManager bundleManager = framework.getBundleManager();
            bundleManager.beginStart(bundle, options);
        }
    }

    /**
     * Stops a bundle through the bundle manager.
     *
     * @param bundle the bundle generation to stop
     * @param options the options of {@link Bundle#stop(int)}
     * @throws BundleException if the bundle manager cannot stop the bundle
     */
    @Override
    public void stop(BundleGeneration bundle, int options) throws BundleException {
        synchronized (lock) {
            BundleManager bundleManager = framework.getBundleManager();

            bundleManager.beginStop(bundle, options);
        }
    }

    public int getStartLevel() {
        return startLevel;
    }

    /**
     * Changes the active start level in a different thread. When the change is complete, the
     * service fires a framework {@code STARTLEVEL_CHANGED} event.
     *
     * @param desiredStartLevel the new active start level
     * @throws SecurityException if a security manager is installed and the caller does not have
     *     {@link AdminPermission#STARTLEVEL} for the System Bundle
     * @throws IllegalArgumentException if {@code desiredStartLevel} is less than 1
     */
    @Override
    public void setStartLevel(int desiredStartLevel) {
        Bundle systemBundle = framework.getBundleManager().getBundle(0);
        SecurityUtils.checkAdminPermission(systemBundle, AdminPermission.STARTLEVEL);

        checkStartLevel(desiredStartLevel);

        serialExecutor.execute(new SetStartLevel(desiredStartLevel, true));
    }

    /**
     * Returns the start level of a bundle. The start level of the System Bundle is 0.
     *
     * @param bundle the bundle
     * @return the start level of the bundle
     * @throws IllegalArgumentException if the bundle is uninstalled, or if a different framework
     *     instance created the bundle
     */
    @Override
    public int getBundleStartLevel(Bundle bundle) {
        checkBundle(bundle);

        return readBundleStartLevel(bundle);
    }

    /**
     * Reads the start level of a bundle. The method also accepts an uninstalled bundle.
     *
     * @param bundle a bundle of this framework instance
     * @return the start level of the bundle, or 0 for the System Bundle
     */
    private int readBundleStartLevel(Bundle bundle) {
        if (bundle.getBundleId() == 0) {
            return 0;
        }

        return store.getBundleStartLevel(bundle);
    }

    /**
     * Sets the start level of a bundle in the store. Then the service compares the start level of
     * the bundle with the active start level, in a different thread. If the start level of the
     * bundle is at or below the active start level and the autostart setting of the bundle is not
     * {@link AutostartSetting#STOPPED}, the service starts the bundle with {@link
     * Bundle#START_TRANSIENT}, and also with {@link Bundle#START_ACTIVATION_POLICY} for {@link
     * AutostartSetting#ACTIVATION_POLICY}. If the start level of the bundle is above the active
     * start level, the service stops the bundle with {@link Bundle#STOP_TRANSIENT}. A failure of
     * the start or the stop gives a framework {@code ERROR} event. The store write has the
     * permissions of the service, not of the caller.
     *
     * @param bundle the bundle
     * @param startLevel the new start level of the bundle
     * @throws SecurityException if a security manager is installed and the caller does not have
     *     {@link AdminPermission#EXECUTE} for the bundle
     * @throws IllegalArgumentException if the bundle is the System Bundle, if the bundle is
     *     uninstalled, if a different framework instance created the bundle, or if {@code
     *     startLevel} is less than 1
     */
    @Override
    public void setBundleStartLevel(Bundle bundle, int startLevel) {
        SecurityUtils.checkAdminPermission(bundle, AdminPermission.EXECUTE);

        checkBundle(bundle);

        if (bundle.getBundleId() == 0) {
            throw new IllegalArgumentException(
                    "Cannot change the start level of the System Bundle");
        }

        checkStartLevel(startLevel);

        privileged(() -> store.setBundleStartLevel(bundle, startLevel));

        serialExecutor.execute(new ApplyBundleStartLevel((BundleController) bundle));
    }

    /**
     * Returns the initial bundle start level from the store.
     *
     * @return the start level that the service gives to each new bundle
     */
    public int getInitialBundleStartLevel() {
        return store.getInitialBundleStartLevel();
    }

    /**
     * Sets the initial bundle start level in the store. A bundle that is already installed keeps
     * its start level. The store write has the permissions of the service, not of the caller.
     *
     * @param initialBundleStartLevel the start level that the service gives to each new bundle
     * @throws SecurityException if a security manager is installed and the caller does not have
     *     {@link AdminPermission#STARTLEVEL} for the System Bundle
     * @throws IllegalArgumentException if {@code initialBundleStartLevel} is less than 1
     */
    @Override
    public void setInitialBundleStartLevel(int initialBundleStartLevel) {
        Bundle systemBundle = framework.getBundleManager().getBundle(0);
        SecurityUtils.checkAdminPermission(systemBundle, AdminPermission.STARTLEVEL);

        checkStartLevel(initialBundleStartLevel);

        privileged(() -> store.setInitialBundleStartLevel(initialBundleStartLevel));
    }

    /**
     * Checks a bundle that a caller of the service gives.
     *
     * @param bundle the bundle
     * @throws IllegalArgumentException if the bundle is uninstalled, or if a different framework
     *     instance created the bundle
     */
    private void checkBundle(Bundle bundle) {
        BundleManager manager = framework.getBundleManager();
        if (!manager.isOwnBundle(bundle)) {
            throw new IllegalArgumentException(
                    "Bundle was not created by this framework instance: " + bundle);
        }

        if (bundle.getState() == Bundle.UNINSTALLED) {
            throw new IllegalArgumentException("Bundle is uninstalled: " + bundle);
        }
    }

    /**
     * Checks a start level that a caller of the service gives.
     *
     * @param startLevel the start level
     * @throws IllegalArgumentException if {@code startLevel} is less than 1
     */
    private static void checkStartLevel(int startLevel) {
        if (startLevel < 1) {
            throw new IllegalArgumentException("Invalid start level: " + startLevel);
        }
    }

    /**
     * Runs a store write with the permissions of this service, not of the caller.
     *
     * @param write the store write
     */
    private static void privileged(Runnable write) {
        if (System.getSecurityManager() == null) {
            write.run();
            return;
        }

        AccessController.doPrivileged(
                (PrivilegedAction<Void>)
                        () -> {
                            write.run();
                            return null;
                        });
    }

    @Override
    public boolean isBundlePersistentlyStarted(Bundle bundle) {
        return ((BundleController) bundle).getAutostartSetting() != AutostartSetting.STOPPED;
    }

    @Override
    public boolean isBundleActivationPolicyUsed(Bundle bundle) {
        return ((BundleController) bundle).getAutostartSetting()
                == AutostartSetting.ACTIVATION_POLICY;
    }

    /**
     * Handles the bundle events of the framework. For an {@code INSTALLED} event, the method stores
     * the start level of the bundle, and starts the bundle if it is persistently started and its
     * start level is met. For an {@code UNINSTALLED} event, the method removes the start level of
     * the bundle from the store.
     *
     * @param bundleEvent the bundle event
     */
    @Override
    public void bundleChanged(BundleEvent bundleEvent) {
        if (bundleEvent.getType() == BundleEvent.INSTALLED) {
            BundleController bundle = (BundleController) bundleEvent.getBundle();

            int bundleStartLevel = store.getBundleStartLevel(bundle);
            store.setBundleStartLevel(bundle, bundleStartLevel);

            if (startLevel >= bundleStartLevel
                    && bundle.getAutostartSetting() != AutostartSetting.STOPPED) {
                synchronized (lock) {
                    startPersistent(framework.getBundleManager(), bundle);
                }
            }
        } else if (bundleEvent.getType() == BundleEvent.UNINSTALLED) {
            BundleController bundle = (BundleController) bundleEvent.getBundle();

            store.clearBundleStartLevel(bundle);
        }
    }

    /**
     * Returns the installed bundles that the active start level controls, in the order of bundle
     * id. The system bundle, uninstalled bundles and fragment bundles are not in the result.
     *
     * @param bundleManager the bundle manager
     * @return the bundles
     */
    private static List<BundleController> controlledBundles(BundleManager bundleManager) {
        List<BundleController> result = new ArrayList<>();
        for (BundleController bundle : bundleManager.getBundles()) {
            if (bundle.getBundleId() == 0 || bundle.getState() == Bundle.UNINSTALLED) {
                continue;
            }
            if (bundle.getCurrentGeneration() instanceof BundleGeneration) {
                result.add(bundle);
            }
        }

        result.sort(Comparator.comparingLong(BundleController::getBundleId));

        return result;
    }

    /**
     * Starts a bundle whose autostart setting is not {@link AutostartSetting#STOPPED}. The start
     * uses {@link Bundle#START_TRANSIENT}, and also {@link Bundle#START_ACTIVATION_POLICY} for
     * {@link AutostartSetting#ACTIVATION_POLICY}. A failure gives a framework {@code ERROR} event.
     *
     * @param bundleManager the bundle manager
     * @param bundle the bundle to start
     */
    private static void startPersistent(BundleManager bundleManager, BundleController bundle) {
        AutostartSetting setting = bundle.getAutostartSetting();
        if (setting == AutostartSetting.STOPPED
                || !(bundle.getCurrentGeneration() instanceof BundleGeneration)) {
            return;
        }

        int options = Bundle.START_TRANSIENT;
        if (setting == AutostartSetting.ACTIVATION_POLICY) {
            options |= Bundle.START_ACTIVATION_POLICY;
        }

        BundleGeneration generation = (BundleGeneration) bundle.getCurrentGeneration();
        try {
            bundleManager.beginStart(generation, options);
        } catch (BundleException be) {
            bundleManager.fireFrameworkEvent(new FrameworkEvent(FrameworkEvent.ERROR, bundle, be));
        }
    }

    private static void stopTransient(BundleManager bundleManager, BundleController bundle) {
        BundleGeneration generation = (BundleGeneration) bundle.getCurrentGeneration();
        try {
            bundleManager.beginStop(generation, Bundle.STOP_TRANSIENT);
        } catch (BundleException be) {
            bundleManager.fireFrameworkEvent(new FrameworkEvent(FrameworkEvent.ERROR, bundle, be));
        }
    }

    /**
     * The start manager that the framework uses while this service runs. It changes the active
     * start level in the calling thread. A change to a level above 0 fires no framework {@code
     * STARTLEVEL_CHANGED} event. A change to level 0 fires the event.
     */
    private final class FrameworkStartManager implements StartManager {
        @Override
        public void start(BundleGeneration bundle, int options) throws BundleException {
            StartLevelImpl.this.start(bundle, options);
        }

        @Override
        public void stop(BundleGeneration bundle, int options) throws BundleException {
            StartLevelImpl.this.stop(bundle, options);
        }

        @Override
        public void setStartLevel(int startLevel) {
            SetStartLevel change = new SetStartLevel(startLevel, startLevel == 0);
            change.run();
        }
    }

    private class ApplyBundleStartLevel implements Runnable {
        final BundleController bundle;

        private ApplyBundleStartLevel(BundleController bundle) {
            this.bundle = bundle;
        }

        public void run() {
            BundleManager bundleManager = framework.getBundleManager();

            synchronized (lock) {
                if (bundle.getBundleId() == 0
                        || bundle.getState() == Bundle.UNINSTALLED
                        || !(bundle.getCurrentGeneration() instanceof BundleGeneration)) {
                    return;
                }

                if (readBundleStartLevel(bundle) <= startLevel) {
                    startPersistent(bundleManager, bundle);
                } else {
                    stopTransient(bundleManager, bundle);
                }
            }
        }
    }

    private class SetStartLevel implements Runnable {
        final int desiredStartLevel;
        final boolean fireEvent;

        /**
         * Creates a change of the active start level.
         *
         * @param desiredStartLevel the new active start level
         * @param fireEvent {@code true} to fire a framework {@code STARTLEVEL_CHANGED} event when
         *     the change is complete
         */
        private SetStartLevel(int desiredStartLevel, boolean fireEvent) {
            assert desiredStartLevel >= 0;

            this.desiredStartLevel = desiredStartLevel;
            this.fireEvent = fireEvent;
        }

        public void run() {
            BundleManager bundleManager = framework.getBundleManager();

            synchronized (lock) {
                List<BundleController> bundles = controlledBundles(bundleManager);

                while (startLevel < desiredStartLevel) {
                    startLevel++;

                    for (BundleController bundle : bundles) {
                        if (startLevel == readBundleStartLevel(bundle)) {
                            startPersistent(bundleManager, bundle);
                        }
                    }
                }

                Collections.reverse(bundles);

                while (startLevel > desiredStartLevel) {
                    for (BundleController bundle : bundles) {
                        if (startLevel == readBundleStartLevel(bundle)) {
                            stopTransient(bundleManager, bundle);
                        }
                    }

                    startLevel--;
                }

                if (fireEvent) {
                    bundleManager.fireFrameworkEvent(
                            new FrameworkEvent(
                                    FrameworkEvent.STARTLEVEL_CHANGED,
                                    bundleManager.getBundle(0),
                                    null));
                }
            }
        }
    }
}
