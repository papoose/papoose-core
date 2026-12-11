// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import java.util.Queue;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A handy wrapper class that conveniently queues runnables for execution.
 *
 * <p>Use this class when you need to have multiple queues feeding a single thread pool.
 */
public class SerialExecutor implements Executor {
    private static final String CLASS_NAME = SerialExecutor.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final Queue<Runnable> tasks = new LinkedBlockingQueue<>();
    private final Executor executor;
    private Runnable active;

    /**
     * Initialzed the serial executor with a shared executor delegate.
     *
     * @param executor the shared executor that is fed by this queue
     */
    public SerialExecutor(Executor executor) {
        if (executor == null) {
            throw new IllegalArgumentException("Executor is null");
        }

        if (LOGGER.isLoggable(Level.CONFIG)) {
            LOGGER.config("executor: " + executor);
        }

        this.executor = executor;
    }

    /**
     * Executes the given command at some time in the future. The command may execute in a new
     * thread, in a pooled thread, or in the calling thread, at the discretion of the {@code
     * Executor} that this class was constructed with.
     *
     * @param runnable the runnable task
     * @throws java.util.concurrent.RejectedExecutionException if this task cannot be accepted for
     *     execution.
     * @throws NullPointerException if command is null
     */
    public synchronized void execute(final Runnable runnable) {
        tasks.offer(
                () -> {
                    try {
                        runnable.run();
                    } finally {
                        scheduleNext();
                    }
                });

        if (active == null) {
            scheduleNext();
        }
    }

    /** Poll the queue for more work. If a runnable is found then send it to executor. */
    protected synchronized void scheduleNext() {
        if ((active = tasks.poll()) != null) {
            executor.execute(active);
        }
    }
}
