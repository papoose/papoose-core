// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/** */
public class PapooseLoadPropertiesTest {
    @Test
    public void testCloseFailureKeepsLoadedProperties() {
        Properties result = new Properties();

        Papoose.loadProperties(
                result,
                new ByteArrayInputStream("key=value".getBytes(StandardCharsets.ISO_8859_1)) {
                    @Override
                    public void close() throws IOException {
                        throw new IOException("close failed");
                    }
                });

        assertEquals("value", result.getProperty("key"));
    }

    @Test
    public void testNullStream() {
        Properties result = new Properties();

        Papoose.loadProperties(result, null);

        assertEquals(0, result.size());
    }
}
