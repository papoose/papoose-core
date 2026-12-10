// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;


/**
 * A latch that a caller can set and clear. If the latch is set, {@link #await(long)} waits. If the latch is clear, {@link #await(long)} returns at once.
 */
public class ResetableLatch
{
    private final AtomicReference<CountDownLatch> reference = new AtomicReference<>();

    /**
     * Sets a new latch with a count of one.
     */
    public void set()
    {
        reference.set(new CountDownLatch(1));
    }

    /**
     * Clears the latch.
     */
    public void clear()
    {
        reference.set(null);
    }

    /**
     * Waits on the latch for at most the given time if a latch is set. Returns at once if no latch is set.
     *
     * @param milliseconds the maximum time to wait, in milliseconds
     * @throws InterruptedException if another thread interrupts the current thread during the wait
     */
    public void await(long milliseconds) throws InterruptedException
    {
        CountDownLatch latch = reference.get();
        if (latch != null) latch.await(milliseconds, TimeUnit.MILLISECONDS);
    }
}
