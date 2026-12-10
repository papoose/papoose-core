// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Logger;

import org.osgi.framework.FrameworkEvent;


/**
 * A {@link java.util.concurrent.Future} that returns the {@link org.osgi.framework.FrameworkEvent} of a stopped OSGi
 * {@link org.osgi.framework.launch.Framework} instance.  This class is used
 * for {@link org.osgi.framework.launch.Framework#waitForStop(long)} and is
 * "triggered" when {@link #setFrameworkEvent(org.osgi.framework.FrameworkEvent)} is used to set
 * the return value.
 */
class FutureFrameworkEvent implements Future<FrameworkEvent>
{
    private final static String CLASS_NAME = FutureFrameworkEvent.class.getName();
    private final static Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final CountDownLatch latch;
    private volatile FrameworkEvent frameworkEvent = null;

    FutureFrameworkEvent()
    {
        this.latch = new CountDownLatch(1);
        LOGGER.config("Configured with a countdown latch");
    }

    FrameworkEvent getFrameworkEvent()
    {
        return frameworkEvent;
    }

    void setFrameworkEvent(FrameworkEvent frameworkEvent)
    {
        assert !isDone();

        this.frameworkEvent = frameworkEvent;
        latch.countDown();
    }

    public boolean cancel(boolean mayInterruptIfRunning)
    {
        return false;
    }

    public boolean isCancelled()
    {
        return false;
    }

    public boolean isDone()
    {
        boolean result = latch.getCount() == 0;

        return result;
    }

    public FrameworkEvent get() throws InterruptedException, ExecutionException
    {
        latch.await();

        return frameworkEvent;
    }

    public FrameworkEvent get(long timeout, TimeUnit unit) throws InterruptedException, ExecutionException, TimeoutException
    {
        if (!latch.await(timeout, unit)) throw new TimeoutException();

        return frameworkEvent;
    }
}
