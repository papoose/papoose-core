// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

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
import org.papoose.core.util.SerialExecutor;

import java.util.HashSet;
import java.util.Set;

/**
 * Implements the OSGi start level service.
 *
 * <p>This class also implements the start manager of the framework and a synchronous bundle
 * listener.
 */
public class StartLevelImpl implements StartManager, StartLevel, SynchronousBundleListener {
    private final Object lock = new Object();
    private final Set<StartedState> started = new HashSet<>();
    private volatile Papoose framework;
    private volatile StartManager savedStartManager;
    private volatile SerialExecutor serialExecutor;
    private volatile StartLevelStore store;
    private volatile ServiceRegistration serviceRegistration;
    private volatile int startLevel = 0;
    private volatile int initialBundleStartLevel = 1;

    /**
     * Starts the service for a framework.
     *
     * <p>This method saves the start manager of the framework. Then it sets this object as the
     * start manager. If the system bundle context has a {@link StartLevelStore} service, this
     * method uses that service as the store. Otherwise it uses a new {@link
     * DefaultStartLevelStore}. This method starts the store, adds this object as a bundle listener,
     * and registers this object as a {@link StartLevel} service.
     *
     * @param framework the framework that the service belongs to
     */
    public void start(Papoose framework) {
        this.framework = framework;

        savedStartManager = framework.getStartManager();
        framework.setStartManager(this);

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

        systemBundleContext.addBundleListener(this);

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

        systemBundleContext.removeBundleListener(this);

        store.stop();

        framework.setStartManager(savedStartManager);

        savedStartManager = null;
        serviceRegistration = null;
        store = null;
        framework = null;

        started.clear();
    }

    @Override
    public void start(BundleGeneration bundle, int options) throws BundleException {
        synchronized (lock) {
            BundleController bundleController = bundle.getBundleController();

            if (startLevel >= getBundleStartLevel(bundleController)) {
                BundleManager bundleManager = framework.getBundleManager();
                try {
                    bundleManager.beginStart(
                            (BundleGeneration) bundleController.getCurrentGeneration(), options);
                } catch (BundleException be) {
                    bundleManager.fireFrameworkEvent(
                            new FrameworkEvent(FrameworkEvent.ERROR, bundleController, be));
                }
            }

            started.add(new StartedState(bundleController, options));
        }
    }

    @Override
    public void stop(BundleGeneration bundle, int options) throws BundleException {
        synchronized (lock) {
            BundleController bundleController = bundle.getBundleController();

            if (bundleController.getState() == Bundle.ACTIVE) {
                started.remove(new StartedState(bundleController));

                BundleManager bundleManager = framework.getBundleManager();
                try {
                    bundleManager.beginStop(
                            (BundleGeneration) bundleController.getCurrentGeneration(), options);
                } catch (BundleException be) {
                    bundleManager.fireFrameworkEvent(
                            new FrameworkEvent(FrameworkEvent.ERROR, bundleController, be));
                }
            }
        }
    }

    public int getStartLevel() {
        return startLevel;
    }

    @Override
    public void setStartLevel(int desiredStartLevel) {
        serialExecutor.execute(new SetStartLevel(desiredStartLevel));
    }

    @Override
    public int getBundleStartLevel(Bundle bundle) {
        return store.getBundleStartLevel(bundle);
    }

    @Override
    public void setBundleStartLevel(Bundle bundle, int startLevel) {
        store.setBundleStartLevel(bundle, startLevel);
    }

    public int getInitialBundleStartLevel() {
        return initialBundleStartLevel;
    }

    public void setInitialBundleStartLevel(int initialBundleStartLevel) {
        this.initialBundleStartLevel = initialBundleStartLevel;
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

    @Override
    public void bundleChanged(BundleEvent bundleEvent) {
        if (bundleEvent.getType() == BundleEvent.INSTALLED) {
            BundleController bundle = (BundleController) bundleEvent.getBundle();

            if (isBundlePersistentlyStarted(bundle)) {
                started.add(new StartedState(bundle));
                try {
                    start((BundleGeneration) bundle.getCurrentGeneration(), Bundle.START_TRANSIENT);
                } catch (BundleException e) {
                    framework
                            .getBundleManager()
                            .fireFrameworkEvent(
                                    new FrameworkEvent(FrameworkEvent.ERROR, bundle, e));
                }
            }
        } else if (bundleEvent.getType() == BundleEvent.UNINSTALLED) {
            BundleController bundle = (BundleController) bundleEvent.getBundle();

            store.clearBundleStartLevel(bundle);
            started.remove(new StartedState(bundle));
            try {
                stop((BundleGeneration) bundle.getCurrentGeneration(), Bundle.STOP_TRANSIENT);
            } catch (BundleException e) {
                framework
                        .getBundleManager()
                        .fireFrameworkEvent(new FrameworkEvent(FrameworkEvent.ERROR, bundle, e));
            }
        }
    }

    private static class StartedState {
        private final BundleController bundleController;
        private volatile int options;

        private StartedState(BundleController bundleController) {
            this(bundleController, Bundle.START_TRANSIENT);
        }

        private StartedState(BundleController bundleController, int options) {
            assert bundleController != null;

            this.bundleController = bundleController;
            this.options = options;
        }

        public BundleController getBundleController() {
            return bundleController;
        }

        public int getOptions() {
            return options;
        }

        public void clearOptions() {
            options = Bundle.START_TRANSIENT;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (o == null || getClass() != o.getClass()) {
                return false;
            }

            StartedState that = (StartedState) o;

            return bundleController.equals(that.bundleController);
        }

        @Override
        public int hashCode() {
            return bundleController.hashCode();
        }
    }

    private class SetStartLevel implements Runnable {
        final int desiredStartLevel;

        private SetStartLevel(int desiredStartLevel) {
            assert desiredStartLevel >= 0;

            this.desiredStartLevel = desiredStartLevel;
        }

        public void run() {
            BundleManager bundleManager = framework.getBundleManager();

            synchronized (lock) {
                if (startLevel < desiredStartLevel) {
                    while (startLevel < desiredStartLevel) {
                        startLevel++;

                        for (StartedState startedState : started) {
                            BundleController bundleController = startedState.getBundleController();

                            if (startLevel
                                    == StartLevelImpl.this.getBundleStartLevel(bundleController)) {
                                try {
                                    bundleManager.beginStart(
                                            (BundleGeneration)
                                                    bundleController.getCurrentGeneration(),
                                            startedState.getOptions());
                                    startedState.clearOptions();
                                } catch (BundleException be) {
                                    bundleManager.fireFrameworkEvent(
                                            new FrameworkEvent(
                                                    FrameworkEvent.ERROR, bundleController, be));
                                }
                            }
                        }
                    }
                } else if (startLevel > desiredStartLevel) {
                    while (startLevel > desiredStartLevel) {
                        for (StartedState startedState : started) {
                            BundleController bundleController = startedState.getBundleController();

                            if (startLevel
                                    == StartLevelImpl.this.getBundleStartLevel(bundleController)) {
                                try {
                                    bundleManager.beginStop(
                                            (BundleGeneration)
                                                    bundleController.getCurrentGeneration(),
                                            Bundle.STOP_TRANSIENT);
                                } catch (Exception e) {
                                    bundleManager.fireFrameworkEvent(
                                            new FrameworkEvent(
                                                    FrameworkEvent.ERROR, bundleController, e));
                                }
                            }
                        }

                        startLevel--;
                    }
                }

                bundleManager.fireFrameworkEvent(
                        new FrameworkEvent(
                                FrameworkEvent.STARTLEVEL_CHANGED,
                                bundleManager.getBundle(0),
                                null));
            }
        }
    }
}
