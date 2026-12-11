// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/** */
public class DefaultStartLevelStoreTest {
    private static final File FILE = new File("start-level.properties");

    @Test(expected = FatalError.class)
    public void testLoadCloseFailureIsFatal() {
        DefaultStartLevelStore.load(
                new Properties(),
                new ByteArrayInputStream("initial=1".getBytes(StandardCharsets.ISO_8859_1)) {
                    @Override
                    public void close() throws IOException {
                        throw new IOException("close failed");
                    }
                },
                FILE);
    }

    @Test(expected = FatalError.class)
    public void testSaveCloseFailureIsFatal() {
        Properties properties = new Properties();
        properties.setProperty("initial", "1");

        DefaultStartLevelStore.save(
                properties,
                new ByteArrayOutputStream() {
                    @Override
                    public void close() throws IOException {
                        throw new IOException("close failed");
                    }
                },
                FILE);
    }
}
