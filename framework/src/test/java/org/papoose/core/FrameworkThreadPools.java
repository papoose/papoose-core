// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Gives tests control of the thread pool of a framework. */
public final class FrameworkThreadPools {
    private FrameworkThreadPools() {}

    /**
     * Sets the keep-alive time of the thread pool to 1 millisecond and waits until the pool has no
     * threads. The next task then runs on a new thread, which inherits the access control context
     * of the caller that submits the task.
     *
     * @param frameworkName the name of the framework
     * @throws InterruptedException if an interrupt stops the wait
     */
    public static void awaitEmpty(String frameworkName) throws InterruptedException {
        Papoose papoose = Papoose.getFramework(frameworkName);
        ThreadPoolExecutor executor = (ThreadPoolExecutor) papoose.getExecutorService();
        executor.setKeepAliveTime(1, TimeUnit.MILLISECONDS);

        while (executor.getPoolSize() > 0) {
            Thread.sleep(10);
        }
    }
}
