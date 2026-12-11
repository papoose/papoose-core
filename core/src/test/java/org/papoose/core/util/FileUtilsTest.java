// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;

/** Tests {@link FileUtils}. */
public class FileUtilsTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void deleteRemovesTreeOfFiles() throws Exception {
        File root = folder.newFolder("tree");
        File sub = new File(root, "sub");
        assertTrue(sub.mkdir());
        assertTrue(new File(sub, "a.txt").createNewFile());

        assertTrue(FileUtils.delete(root));
        assertFalse(root.exists());
    }

    @Test
    public void deleteReportsFailureForDirectoryThatCannotBeListed() throws Exception {
        File locked = folder.newFolder("locked");
        assertTrue(new File(locked, "a.txt").createNewFile());
        assertTrue(locked.setReadable(false));
        assertTrue(locked.setExecutable(false));
        try {
            Assume.assumeTrue("directory can still be listed", locked.listFiles() == null);

            assertFalse(FileUtils.delete(locked));
        } finally {
            locked.setReadable(true);
            locked.setExecutable(true);
        }
    }
}
