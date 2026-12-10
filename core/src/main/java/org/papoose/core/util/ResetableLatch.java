// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;


/**
 *
 */
public class ResetableLatch
{
    private final AtomicReference<CountDownLatch> reference = new AtomicReference<CountDownLatch>();

    public void set()
    {
        reference.set(new CountDownLatch(1));
    }

    public void clear()
    {
        reference.set(null);
    }

    public void await(long milliseconds) throws InterruptedException
    {
        CountDownLatch latch = reference.get();
        if (latch != null) latch.await(milliseconds, TimeUnit.MILLISECONDS);
    }
}
