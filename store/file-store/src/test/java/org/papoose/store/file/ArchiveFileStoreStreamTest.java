// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.jar.Attributes;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/** */
public class ArchiveFileStoreStreamTest {
    @Test(expected = IOException.class)
    public void testReadMainAttributesCloseFailure() throws IOException {
        ArchiveFileStore.readMainAttributes(
                new ByteArrayInputStream(jar()) {
                    @Override
                    public void close() throws IOException {
                        throw new IOException("close failed");
                    }
                });
    }

    @Test(expected = IOException.class)
    public void testCopyArchiveCloseFailure() throws IOException {
        ArchiveFileStore.copyArchive(
                new ByteArrayInputStream(jar()),
                new ByteArrayOutputStream() {
                    @Override
                    public void close() throws IOException {
                        throw new IOException("close failed");
                    }
                });
    }

    private static byte[] jar() throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        new JarOutputStream(bytes, manifest).close();
        return bytes.toByteArray();
    }
}
