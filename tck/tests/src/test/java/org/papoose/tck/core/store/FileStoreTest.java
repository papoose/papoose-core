// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.tck.core.store;

import java.io.File;
import java.time.Clock;

import org.junit.After;
import org.junit.Before;

import org.papoose.core.spi.Store;
import org.papoose.core.util.FileUtils;
import org.papoose.store.file.FileStore;
import org.papoose.store.test.BaseStoreTest;


/**
 * @version $Revision: $ $Date: $
 */
public class FileStoreTest extends BaseStoreTest
{
    private File testDirectory;

    @Override
    protected Store createStore(Clock clock)
    {
        return new FileStore(testDirectory, clock);
    }

    @Before
    @SuppressWarnings("ResultOfMethodCallIgnored")
    public void setUp() throws Exception
    {
        testDirectory = File.createTempFile("papoose", "test");
        testDirectory.delete();
        testDirectory.mkdir();
    }

    @After
    public void tearDown() throws Exception
    {
        FileUtils.delete(testDirectory);
    }
}
