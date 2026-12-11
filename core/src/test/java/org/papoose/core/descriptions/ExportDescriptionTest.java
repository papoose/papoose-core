// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

/** Tests the reference count of {@link ExportDescription}. */
public class ExportDescriptionTest {
    @Test
    public void referenceCountDoesNotLoseUpdatesFromConcurrentThreads() throws Exception {
        final ExportDescription description =
                new ExportDescription(Collections.singleton("a.b"), new HashMap<>());
        final int threadCount = 8;
        final int perThread = 200_000;

        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            Thread thread =
                    new Thread(
                            () -> {
                                for (int n = 0; n < perThread; n++) {
                                    description.incrementReferenceCount();
                                }
                            });
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads) {
            thread.join();
        }

        assertEquals(threadCount * perThread, description.getReferenceCount());
    }
}
