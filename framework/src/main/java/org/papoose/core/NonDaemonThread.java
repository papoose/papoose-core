// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.FrameworkEvent;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Waits until a framework stops. A thread that is not a daemon thread runs this task, so the VM
 * keeps running while the framework runs. An update does not end the wait.
 */
class NonDaemonThread implements Runnable {
    private static final String CLASS_NAME = NonDaemonThread.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final Papoose framework;

    NonDaemonThread(Papoose framework) {
        this.framework = framework;
    }

    public void run() {
        try {
            FrameworkEvent event;
            do {
                event = framework.waitForStop(0);
            } while (event.getType() == FrameworkEvent.STOPPED_UPDATE);
        } catch (InterruptedException e) {
            LOGGER.log(Level.FINEST, "Non-daemon thread interrupted", e);
            Thread.currentThread().interrupt();
        }
    }
}
