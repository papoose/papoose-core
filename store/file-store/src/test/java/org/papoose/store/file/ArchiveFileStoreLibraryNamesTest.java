// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** Tests the file names that an archive store searches for a native library. */
public class ArchiveFileStoreLibraryNamesTest {
    @Test
    public void candidateNamesIncludeEachLibraryExtension() {
        String mapped = System.mapLibraryName("nativecode");
        int dot = mapped.lastIndexOf('.');
        String base = dot < 0 ? mapped : mapped.substring(0, dot);

        assertEquals(
                Arrays.asList(mapped, base + ".1", base + ".test"),
                ArchiveFileStore.libraryNames("nativecode", "1, test"));
        assertEquals(
                Collections.singletonList(mapped),
                ArchiveFileStore.libraryNames("nativecode", null));
    }
}
