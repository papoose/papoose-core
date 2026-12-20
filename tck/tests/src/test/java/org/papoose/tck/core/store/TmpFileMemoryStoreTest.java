// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.tck.core.store;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.papoose.core.spi.Store;
import org.papoose.core.util.FileUtils;
import org.papoose.store.memory.TmpFileMemoryStore;
import org.papoose.store.test.BaseStoreTest;

import java.io.File;
import java.time.Clock;

/** */
public class TmpFileMemoryStoreTest extends BaseStoreTest {
    private File testDirectory;

    /**
     * Tmp file memory stores do not support persistent archive stores
     *
     * @throws Exception if an error occurs
     */
    @Test
    public void testLoadArchiveStore() throws Exception {}

    /**
     * Tmp file memory stores do not support persistent archive stores
     *
     * @throws Exception if an error occurs
     */
    @Test
    public void removeArchiveStoreMakesOlderGenerationCurrent() throws Exception {}

    /**
     * Tmp file memory stores do not support persistent bundle stores
     *
     * @throws Exception if an error occurs
     */
    @Test
    public void testBundleStorePersistence() throws Exception {}

    @Override
    protected Store createStore(Clock clock) {
        return new TmpFileMemoryStore(testDirectory, clock);
    }

    @Before
    @SuppressWarnings("ResultOfMethodCallIgnored")
    public void setUp() throws Exception {
        testDirectory = File.createTempFile("papoose", "test");
        testDirectory.delete();
        testDirectory.mkdir();
    }

    @After
    public void tearDown() throws Exception {
        FileUtils.delete(testDirectory);
    }
}
