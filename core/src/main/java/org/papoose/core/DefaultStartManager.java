// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.osgi.framework.FrameworkEvent;
import org.papoose.core.spi.StartManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * The start manager of a framework without the Start Level service. It sends each request to start
 * or stop a bundle to the bundle manager. When the framework starts, it starts the bundles by their
 * autostart setting. When the framework stops, it stops the active bundles and keeps their
 * autostart setting.
 */
public class DefaultStartManager implements StartManager {
    private final BundleManager bundleManager;

    /**
     * Creates a start manager that sends start and stop requests to the given bundle manager.
     *
     * @param bundleManager the bundle manager, which must not be {@code null}
     */
    public DefaultStartManager(BundleManager bundleManager) {
        assert bundleManager != null;

        this.bundleManager = bundleManager;
    }

    @Override
    public void start(BundleGeneration bundle, int options) throws BundleException {
        bundleManager.beginStart(bundle, options);
    }

    @Override
    public void stop(BundleGeneration bundle, int options) throws BundleException {
        bundleManager.beginStop(bundle, options);
    }

    /**
     * Starts or stops the installed bundles in the calling thread. The system bundle, uninstalled
     * bundles and fragment bundles are not changed.
     *
     * <p>For a start level above 0, the method starts each bundle whose autostart setting is not
     * {@link AutostartSetting#STOPPED}, in the order of bundle id. The start uses {@link
     * Bundle#START_TRANSIENT}, and also {@link Bundle#START_ACTIVATION_POLICY} for {@link
     * AutostartSetting#ACTIVATION_POLICY}. For the start level 0, the method stops each bundle with
     * {@link Bundle#STOP_TRANSIENT}, in the reverse order of bundle id. A failure of a start or a
     * stop gives a framework {@code ERROR} event for the bundle.
     *
     * @param startlevel the new start level
     */
    @Override
    public void setStartLevel(int startlevel) {
        List<BundleController> bundles = new ArrayList<>();
        for (BundleController bundle : bundleManager.getBundles()) {
            if (bundle.getBundleId() != 0
                    && bundle.getState() != Bundle.UNINSTALLED
                    && bundle.getCurrentGeneration() instanceof BundleGeneration) {
                bundles.add(bundle);
            }
        }
        bundles.sort(Comparator.comparingLong(BundleController::getBundleId));

        if (startlevel > 0) {
            for (BundleController bundle : bundles) {
                startPersistent(bundle);
            }
        } else {
            Collections.reverse(bundles);

            for (BundleController bundle : bundles) {
                stopTransient(bundle);
            }
        }
    }

    private void startPersistent(BundleController bundle) {
        AutostartSetting setting = bundle.getAutostartSetting();
        if (setting == AutostartSetting.STOPPED) {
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

    private void stopTransient(BundleController bundle) {
        BundleGeneration generation = (BundleGeneration) bundle.getCurrentGeneration();
        try {
            bundleManager.beginStop(generation, Bundle.STOP_TRANSIENT);
        } catch (BundleException be) {
            bundleManager.fireFrameworkEvent(new FrameworkEvent(FrameworkEvent.ERROR, bundle, be));
        }
    }
}
