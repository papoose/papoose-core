// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

/** Tests {@link JarDigests}. */
public class JarDigestsTest {
    private static final byte[] CONTENT = "content".getBytes(StandardCharsets.UTF_8);
    private static final byte[] OTHER = "other".getBytes(StandardCharsets.UTF_8);

    @Test
    public void onlyRecordedContentMatches() {
        JarDigests digests = new JarDigests();
        digests.add("data.txt", CONTENT);

        assertTrue(digests.matches("data.txt", CONTENT));
        assertFalse(digests.matches("data.txt", OTHER));
        assertFalse(digests.matches("missing.txt", CONTENT));
    }
}
