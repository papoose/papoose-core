// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import java.util.ArrayDeque;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Sends tasks to a shared executor one at a time, in the order of submission.
 *
 * <p>If the shared executor rejects the first task, the caller gets the exception. This executor
 * logs a rejection of a task from the queue. In both cases the next task can run.
 */
public class SerialExecutor implements Executor {
    private static final String CLASS_NAME = SerialExecutor.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final Queue<Runnable> tasks = new ArrayDeque<>();
    private final Executor executor;
    private boolean active;

    /**
     * Creates a serial executor that sends tasks to a shared executor.
     *
     * @param executor the shared executor
     * @throws IllegalArgumentException if the executor is null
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
     * Submits a task if the queue is idle. Otherwise, adds the task to the queue. The shared
     * executor can run a task in the calling thread. The call to the shared executor and the task
     * both run without the lock of this serial executor.
     *
     * <p>If more than one call fails in the same thread, an error has priority over an exception. A
     * {@link VirtualMachineError} or {@link ThreadDeath} has priority over other errors. For
     * failures of the same priority, the first failure has priority.
     *
     * @param runnable the runnable task
     * @throws RejectedExecutionException if the shared executor rejects an immediate submission
     * @throws NullPointerException if the task is null
     * @throws RuntimeException if the executor, a task or a log handler throws a runtime exception
     *     in the calling thread
     * @throws Error if the executor, a task or a log handler throws an error in the calling thread
     */
    public void execute(Runnable runnable) {
        Objects.requireNonNull(runnable);

        if (claimOrQueue(runnable)) {
            submit(runnable, true);
        }
    }

    // Only the thread that claims an idle queue can submit the first task.
    private synchronized boolean claimOrQueue(Runnable runnable) {
        if (active) {
            tasks.add(runnable);
            return false;
        }

        active = true;
        return true;
    }

    private synchronized Runnable poll() {
        Runnable next = tasks.poll();
        active = next != null;
        return next;
    }

    /** Sends the next task to the shared executor after the current task ends. */
    protected void scheduleNext() {
        Runnable next = poll();
        submit(next, false);
    }

    private void submit(Runnable next, boolean callerWaiting) {
        Throwable failure = null;
        while (next != null) {
            Runnable task = next;
            // The last of the two calls to finish, execute or run, takes the next task.
            AtomicBoolean finished = new AtomicBoolean();
            try {
                executor.execute(() -> runTask(task, finished));
                if (!finished.getAndSet(true)) {
                    break;
                }
            } catch (RuntimeException | Error e) {
                // A task that ran in the calling thread can itself throw a rejection.
                if (!callerWaiting && !finished.get() && e instanceof RejectedExecutionException) {
                    try {
                        LOGGER.log(Level.WARNING, "The executor rejected a queued task", e);
                    } catch (RuntimeException | Error logFailure) {
                        failure = combine(failure, logFailure);
                    }
                } else {
                    failure = combine(failure, e);
                }
            }

            callerWaiting = false;
            next = poll();
        }

        throwUnchecked(failure);
    }

    private void runTask(Runnable task, AtomicBoolean finished) {
        Throwable failure = null;
        try {
            task.run();
        } catch (RuntimeException | Error e) {
            failure = e;
        }

        if (finished.getAndSet(true)) {
            try {
                scheduleNext();
            } catch (RuntimeException | Error e) {
                failure = combine(failure, e);
            }
        }
        throwUnchecked(failure);
    }

    private static Throwable combine(Throwable first, Throwable next) {
        if (first == null || first == next) {
            return next;
        }
        if (priority(next) > priority(first)) {
            next.addSuppressed(first);
            return next;
        }

        first.addSuppressed(next);
        return first;
    }

    private static int priority(Throwable failure) {
        if (failure instanceof VirtualMachineError || failure instanceof ThreadDeath) {
            return 2;
        }
        return failure instanceof Error ? 1 : 0;
    }

    private static void throwUnchecked(Throwable failure) {
        if (failure instanceof Error) {
            throw (Error) failure;
        }
        if (failure != null) {
            throw (RuntimeException) failure;
        }
    }
}
