// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Tests {@link JarDigests}. */
public class JarDigestsTest {
    private static final byte[] CONTENT = "content".getBytes(StandardCharsets.UTF_8);
    private static final byte[] OTHER = "other".getBytes(StandardCharsets.UTF_8);

    @Test
    public void onlyRecordedContentMatches() throws Exception {
        byte[] jar = jar("");

        JarDigests digests = JarDigests.of(jar);

        assertTrue(digests.matches("data.txt", CONTENT));
        assertFalse(digests.matches("data.txt", OTHER));
        assertFalse(digests.matches("missing.txt", CONTENT));
    }

    @Test
    public void entriesOfJarWithPreambleAreRecorded() throws Exception {
        byte[] jar = jar("#!/bin/sh\n");

        JarDigests digests = JarDigests.of(jar);

        assertTrue(digests.matches("data.txt", CONTENT));
    }

    private static byte[] jar(String preamble) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.write(preamble.getBytes(StandardCharsets.UTF_8));
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            out.putNextEntry(new ZipEntry("data.txt"));
            out.write(CONTENT);
            out.closeEntry();
        }

        return bytes.toByteArray();
    }
}
