// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Gives tests control of the thread pool of a framework. */
public final class FrameworkThreadPools {
    private FrameworkThreadPools() {}

    /**
     * Waits until the thread pool has no threads. The next task then runs on a new thread. The
     * keep-alive time of the pool is 1 millisecond during the wait.
     *
     * @param frameworkName the name of the framework
     * @throws InterruptedException if an interrupt stops the wait
     */
    public static void awaitEmpty(String frameworkName) throws InterruptedException {
        ThreadPoolExecutor executor = threadPool(frameworkName);
        long keepAliveTime = executor.getKeepAliveTime(TimeUnit.MILLISECONDS);
        executor.setKeepAliveTime(1, TimeUnit.MILLISECONDS);

        while (executor.getPoolSize() > 0) {
            Thread.sleep(10);
        }

        executor.setKeepAliveTime(keepAliveTime, TimeUnit.MILLISECONDS);
    }

    /**
     * Sets the default thread factory in the thread pool and waits until the pool has no threads.
     * The next task then runs on a new thread, which inherits the access control context of the
     * caller that submits the task.
     *
     * @param frameworkName the name of the framework
     * @throws InterruptedException if an interrupt stops the wait
     */
    public static void inheritCallerContext(String frameworkName) throws InterruptedException {
        ThreadPoolExecutor executor = threadPool(frameworkName);
        executor.setThreadFactory(Executors.defaultThreadFactory());

        awaitEmpty(frameworkName);
    }

    private static ThreadPoolExecutor threadPool(String frameworkName) {
        Papoose papoose = Papoose.getFramework(frameworkName);

        return (ThreadPoolExecutor) papoose.getExecutorService();
    }
}
