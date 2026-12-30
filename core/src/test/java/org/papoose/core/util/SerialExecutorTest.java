// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Tests the order of tasks and the effect of a rejection on a serial executor. */
public class SerialExecutorTest {
    private SerialExecutor serial;

    /** A second thread can add tasks during a call to the pool. */
    @Test(timeout = 30000)
    public void tasksAddedDuringARejectedSubmissionRunInOrder() throws Exception {
        CountDownLatch submitting = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        RejectedExecutionException rejection = new RejectedExecutionException();
        AtomicBoolean first = new AtomicBoolean(true);
        serial =
                new SerialExecutor(
                        task -> {
                            if (first.getAndSet(false)) {
                                submitting.countDown();
                                await(release);
                                throw rejection;
                            }
                            task.run();
                        });
        List<Integer> calls = new ArrayList<>();
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<?> initial = threads.submit(() -> serial.execute(() -> calls.add(1)));
            assertTrue(submitting.await(10, TimeUnit.SECONDS));
            Future<?> queued =
                    threads.submit(
                            () -> {
                                serial.execute(() -> calls.add(2));
                                serial.execute(() -> calls.add(3));
                            });
            queued.get(5, TimeUnit.SECONDS);
            assertTrue(calls.isEmpty());

            release.countDown();
            ExecutionException failure = assertThrows(ExecutionException.class, initial::get);
            assertSame(rejection, failure.getCause());
            serial.execute(() -> calls.add(4));
            assertEquals(Arrays.asList(2, 3, 4), calls);
        } finally {
            release.countDown();
            threads.shutdownNow();
        }
    }

    /** Rejections of queued tasks do not stop the queue. */
    @Test
    public void laterTasksRunAfterThePoolRejectsQueuedTasks() {
        Queue<Runnable> pool = new ArrayDeque<>();
        AtomicInteger submissions = new AtomicInteger();
        serial =
                new SerialExecutor(
                        task -> {
                            int attempt = submissions.incrementAndGet();
                            if (attempt == 2 || attempt == 3) {
                                throw new RejectedExecutionException();
                            }
                            pool.add(task);
                        });
        List<Integer> calls = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            int index = i;
            serial.execute(() -> calls.add(index));
        }

        assertEquals(1, pool.size());
        pool.remove().run();
        assertEquals(1, pool.size());
        pool.remove().run();
        pool.remove().run();
        assertEquals(Arrays.asList(1, 4, 5), calls);
        assertTrue(pool.isEmpty());
    }

    /** A task can throw the same exception type as a pool that rejects a task. */
    @Test
    public void exceptionFromAnInlineTaskAdvancesTheQueueOnlyOnce() {
        Queue<Runnable> pool = new ArrayDeque<>();
        AtomicInteger submissions = new AtomicInteger();
        serial =
                new SerialExecutor(
                        task -> {
                            if (submissions.incrementAndGet() == 2) {
                                task.run();
                            } else {
                                pool.add(task);
                            }
                        });
        List<Integer> calls = new ArrayList<>();
        RejectedExecutionException failure = new RejectedExecutionException();
        serial.execute(() -> calls.add(1));
        serial.execute(
                () -> {
                    throw failure;
                });
        serial.execute(() -> calls.add(3));
        serial.execute(() -> calls.add(4));

        Runnable first = pool.remove();
        assertSame(failure, assertThrows(RejectedExecutionException.class, first::run));
        assertEquals(1, pool.size());
        pool.remove().run();
        pool.remove().run();
        assertEquals(Arrays.asList(1, 3, 4), calls);
    }

    /** An error from a task in the queue has priority over a rejection from the pool. */
    @Test
    public void rejectionDoesNotHideAnErrorFromAnInlineTask() {
        RejectedExecutionException rejection = new RejectedExecutionException();
        InternalError error = new InternalError();
        AtomicBoolean first = new AtomicBoolean(true);
        serial =
                new SerialExecutor(
                        task -> {
                            if (first.getAndSet(false)) {
                                serial.execute(
                                        () -> {
                                            throw error;
                                        });
                                throw rejection;
                            }
                            task.run();
                        });

        InternalError thrown = assertThrows(InternalError.class, () -> serial.execute(() -> {}));
        assertSame(error, thrown);
        assertSame(rejection, thrown.getSuppressed()[0]);
    }

    /** A task in the calling thread cannot replace the error that stopped the preceding task. */
    @Test
    public void errorFromAWorkerHasPriorityOverTheNextTaskFailure() {
        Queue<Runnable> pool = new ArrayDeque<>();
        AtomicBoolean first = new AtomicBoolean(true);
        serial =
                new SerialExecutor(
                        task -> {
                            if (first.getAndSet(false)) {
                                pool.add(task);
                            } else {
                                task.run();
                            }
                        });
        ThreadDeath error = new ThreadDeath();
        IllegalStateException failure = new IllegalStateException();
        serial.execute(
                () -> {
                    throw error;
                });
        serial.execute(
                () -> {
                    throw failure;
                });

        Runnable worker = pool.remove();
        assertSame(error, assertThrows(ThreadDeath.class, worker::run));
        assertSame(failure, error.getSuppressed()[0]);
    }

    /** A full pool can run the queue in the calling thread without the executor lock. */
    @Test(timeout = 30000)
    public void callerRunsDoesNotHoldTheMonitorOrNestTasks() throws Exception {
        ThreadPoolExecutor pool =
                new ThreadPoolExecutor(
                        1,
                        1,
                        0,
                        TimeUnit.SECONDS,
                        new SynchronousQueue<>(),
                        new ThreadPoolExecutor.CallerRunsPolicy());
        CountDownLatch busy = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            pool.execute(
                    () -> {
                        busy.countDown();
                        await(release);
                    });
            assertTrue(busy.await(10, TimeUnit.SECONDS));
            serial =
                    new SerialExecutor(
                            task -> {
                                assertFalse(Thread.holdsLock(serial));
                                pool.execute(task);
                            });

            Thread caller = Thread.currentThread();
            AtomicInteger count = new AtomicInteger();
            serial.execute(
                    () -> {
                        assertSame(caller, Thread.currentThread());
                        assertFalse(Thread.holdsLock(serial));
                        for (int i = 0; i < 5000; i++) {
                            serial.execute(count::incrementAndGet);
                        }
                        assertEquals(0, count.get());
                    });
            assertEquals(5000, count.get());
        } finally {
            release.countDown();
            pool.shutdown();
        }
    }

    private static void await(CountDownLatch release) {
        try {
            assertTrue(release.await(15, TimeUnit.SECONDS));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }
}
