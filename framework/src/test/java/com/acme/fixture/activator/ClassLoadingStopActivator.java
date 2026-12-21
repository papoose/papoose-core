// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

/**
 * A bundle activator whose {@code stop} method loads a class from a different bundle. The framework
 * property {@code fixture.load.bundle} gives the symbolic name of that bundle, and the framework
 * property {@code fixture.load.class} gives the class name. After the load, the {@code stop} method
 * sets the system property {@code fixture.load.done} to the name of the loaded class.
 */
public class ClassLoadingStopActivator implements BundleActivator {
    /** The framework property that gives the symbolic name of the bundle to load from. */
    public static final String BUNDLE = "fixture.load.bundle";

    /** The framework property that gives the name of the class to load. */
    public static final String CLASS = "fixture.load.class";

    /** The system property that the {@code stop} method sets after the load. */
    public static final String DONE = "fixture.load.done";

    @Override
    public void start(BundleContext context) {}

    @Override
    public void stop(BundleContext context) throws ClassNotFoundException {
        String symbolicName = context.getProperty(BUNDLE);
        String className = context.getProperty(CLASS);

        for (Bundle bundle : context.getBundles()) {
            if (symbolicName.equals(bundle.getSymbolicName())) {
                Class<?> loaded = bundle.loadClass(className);

                System.setProperty(DONE, loaded.getName());
            }
        }
    }
}
