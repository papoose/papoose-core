// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.tck.core.store;

import org.junit.Test;
import org.papoose.core.spi.Store;
import org.papoose.store.memory.MemoryStore;
import org.papoose.store.test.BaseStoreTest;

import java.time.Clock;

/** */
public class MemoryStoreTest extends BaseStoreTest {
    /**
     * Memory stores do not support data roots
     *
     * @throws Exception if an error occurs
     */
    @Test
    public void testSystemDataRoot() throws Exception {}

    /**
     * Memory stores do not support persistent archive stores
     *
     * @throws Exception if an error occurs
     */
    @Test
    public void testLoadArchiveStore() throws Exception {}

    /**
     * Memory stores do not support persistent archive stores
     *
     * @throws Exception if an error occurs
     */
    @Test
    public void removeArchiveStoreMakesOlderGenerationCurrent() throws Exception {}

    /**
     * Memory stores do not support persistent bundle stores
     *
     * @throws Exception if an error occurs
     */
    @Test
    public void testBundleStorePersistence() throws Exception {}

    @Override
    protected Store createStore(Clock clock) {
        return new MemoryStore(clock);
    }
}
