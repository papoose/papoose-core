// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import com.acme.fixture.Marker;

import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** An activator whose start method waits for a second thread that loads a class of the bundle. */
public class ThreadedLoadStartActivator implements BundleActivator {
    /**
     * Waits for a different thread to load {@link Marker} with the class loader of this class.
     *
     * @throws Exception if the class load fails or takes more than 5 seconds
     */
    @Override
    public void start(BundleContext context) throws Exception {
        ClassLoader classLoader = ThreadedLoadStartActivator.class.getClassLoader();
        String className = Marker.class.getName();
        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            Future<Class<?>> load = executor.submit(() -> classLoader.loadClass(className));
            load.get(5, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }

    @Override
    public void stop(BundleContext context) {}
}
