// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.papoose.core.util.JarDigests;
import org.papoose.core.util.Util;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Tests {@link NestedJarDigests}. */
public class NestedJarDigestsTest {
    private static final byte[] CONTENT = bytes("content");
    private static final byte[] OTHER = bytes("other");
    private static final int LOCAL_LENGTH = 30;
    private static final int CENTRAL_LENGTH = 46;
    private static final int END_LENGTH = 22;

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void onlyEntriesOfJarMatch() throws Exception {
        JarDigests digests = NestedJarDigests.of(jar("", "", ZipEntry.DEFLATED));

        assertTrue(digests.matches("dir/data.txt", CONTENT));
        assertTrue(digests.matches("\u00e4.txt", OTHER));
        assertFalse(digests.matches("dir/data.txt", OTHER));
        assertFalse(digests.matches("dir/", new byte[0]));
        assertFalse(digests.matches("missing.txt", CONTENT));
    }

    @Test
    public void entriesOfOtherJarFormsAreRecorded() throws Exception {
        assertRecordsAllEntries(jar("", "", ZipEntry.STORED));
        assertRecordsAllEntries(jar("#!/bin/sh\n", "", ZipEntry.DEFLATED));
        assertRecordsAllEntries(jar("", "a comment", ZipEntry.DEFLATED));
        assertRecordsAllEntries(jar("#!/bin/sh\n", "a comment", ZipEntry.STORED));
    }

    @Test
    public void entriesOfJarWithTrailingBytesAreRecorded() throws Exception {
        byte[] jar = jar("", "", ZipEntry.DEFLATED);
        byte[] preambleJar = jar("#!/bin/sh\n", "", ZipEntry.DEFLATED);

        assertRecordsAllEntries(Arrays.copyOf(jar, jar.length + 1));
        assertRecordsAllEntries(Arrays.copyOf(preambleJar, preambleJar.length + 512));
    }

    @Test
    public void localHeaderGivesOnlyStartOfData() throws Exception {
        for (int method : new int[] {ZipEntry.STORED, ZipEntry.DEFLATED}) {
            byte[] descriptorFlag = jar("", "", method);
            descriptorFlag[6] |= 8;
            byte[] zeroSizes = jar("", "", method);
            zeroSizes[6] &= ~8;
            Arrays.fill(zeroSizes, 14, 26, (byte) 0);

            assertRecordsAllEntries(descriptorFlag);
            assertRecordsAllEntries(zeroSizes);
        }
    }

    @Test
    public void entriesOfZip64JarAreRecorded() throws Exception {
        assertRecordsAllEntries(zip64(jar("", "", ZipEntry.STORED)));
    }

    @Test
    public void entriesOfJarWithManyEntriesAreRecorded() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (int i = 0; i < 66000; i++) {
                out.putNextEntry(new ZipEntry("entry" + i));
                out.closeEntry();
            }
            out.putNextEntry(new ZipEntry("last"));
            out.write(CONTENT);
            out.closeEntry();
        }

        JarDigests digests = NestedJarDigests.of(bytes.toByteArray());

        assertTrue(digests.matches("entry0", new byte[0]));
        assertTrue(digests.matches("last", CONTENT));
    }

    @Test
    public void damagedEntryIsNotRecorded() throws Exception {
        byte[] checksum = jar("", "", ZipEntry.STORED);
        int data = LOCAL_LENGTH + "dir/data.txt".length();
        assertEquals('c', checksum[data]);
        checksum[data] = 'C';
        byte[] header = jar("", "", ZipEntry.STORED);
        header[0] = 0;

        JarDigests checksumDigests = NestedJarDigests.of(checksum);
        JarDigests headerDigests = NestedJarDigests.of(header);

        assertFalse(checksumDigests.matches("dir/data.txt", bytes("Content")));
        assertFalse(checksumDigests.matches("dir/data.txt", CONTENT));
        assertTrue(checksumDigests.matches("\u00e4.txt", OTHER));
        assertFalse(headerDigests.matches("dir/data.txt", CONTENT));
        assertTrue(headerDigests.matches("\u00e4.txt", OTHER));
    }

    @Test
    public void entryWithDirectoryNameAndContentIsRecorded() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            put(out, "a.txt/", CONTENT, ZipEntry.STORED);
            put(out, "b.txt", CONTENT, ZipEntry.STORED);
            put(out, "c/", new byte[0], ZipEntry.STORED);
        }

        JarDigests digests = NestedJarDigests.of(bytes.toByteArray());

        assertTrue(digests.matches("a.txt/", CONTENT));
        assertTrue(digests.containsFile("a.txt/"));
        assertFalse(digests.containsFile("a.txt"));
        assertTrue(digests.containsFile("b.txt/"));
        assertFalse(digests.containsFile("c/"));
    }

    @Test
    public void lastOfTwoEntriesWithOneNameIsRecorded() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            put(out, "a.txt", CONTENT, ZipEntry.STORED);
            put(out, "b.txt", OTHER, ZipEntry.STORED);
        }
        String text = new String(bytes.toByteArray(), StandardCharsets.ISO_8859_1);
        byte[] jar = text.replace("b.txt", "a.txt").getBytes(StandardCharsets.ISO_8859_1);
        byte[] served = zipFileContent(jar, "a.txt");

        JarDigests digests = NestedJarDigests.of(jar);

        assertTrue(digests.matches("a.txt", served));
        assertFalse(digests.matches("a.txt", CONTENT));
    }

    @Test
    public void firstEntryIsNotRecordedIfLastEntryWithSameNameIsDamaged() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            put(out, "a.txt", CONTENT, ZipEntry.STORED);
            put(out, "b.txt", OTHER, ZipEntry.STORED);
        }
        String text = new String(bytes.toByteArray(), StandardCharsets.ISO_8859_1);
        String damaged = text.replace("b.txt", "a.txt").replace("other", "Other");

        JarDigests digests = NestedJarDigests.of(damaged.getBytes(StandardCharsets.ISO_8859_1));

        assertFalse(digests.matches("a.txt", CONTENT));
        assertFalse(digests.matches("a.txt", bytes("Other")));
    }

    @Test
    public void entryWithTooLargeCompressedSizeIsRecorded() throws Exception {
        byte[] jar = jar("", "", ZipEntry.DEFLATED);
        ByteBuffer buffer = ByteBuffer.wrap(jar).order(ByteOrder.LITTLE_ENDIAN);
        int central = buffer.getInt(jar.length - END_LENGTH + 16);
        buffer.putInt(central + 20, 0x10000);

        assertRecordsAllEntries(jar);
    }

    @Test
    public void contentWithoutCentralDirectoryIsRejected() throws Exception {
        byte[] jar = jar("", "", ZipEntry.DEFLATED);
        byte[] damaged = jar.clone();
        ByteBuffer buffer = ByteBuffer.wrap(damaged).order(ByteOrder.LITTLE_ENDIAN);
        int end = damaged.length - END_LENGTH;
        damaged[buffer.getInt(end + 16)] = 0;

        assertRejected(new byte[0]);
        assertRejected(bytes("this text is not a jar file"));
        assertRejected(Arrays.copyOf(jar, jar.length - 1));
        assertRejected(damaged);
        for (int size : new int[] {1, 50, Integer.MAX_VALUE, -1, -2}) {
            byte[] wrongSize = jar.clone();
            ByteBuffer.wrap(wrongSize).order(ByteOrder.LITTLE_ENDIAN).putInt(end + 12, size);
            assertRejected(wrongSize);
        }
    }

    private static void assertRejected(byte[] content) {
        try {
            NestedJarDigests.of(content);
            fail("The content is accepted");
        } catch (IOException ioe) {
            // The content has no valid central directory.
        }
    }

    private void assertRecordsAllEntries(byte[] jar) throws IOException {
        JarDigests digests = NestedJarDigests.of(jar);

        for (String name : new String[] {"dir/data.txt", "\u00e4.txt"}) {
            byte[] content = zipFileContent(jar, name);
            assertTrue(name, digests.matches(name, content));
        }
        assertTrue(digests.matches("dir/data.txt", CONTENT));
    }

    private byte[] zipFileContent(byte[] jar, String name) throws IOException {
        File file = folder.newFile();
        Files.write(file.toPath(), jar);
        try (ZipFile zip = new ZipFile(file);
                InputStream in = zip.getInputStream(zip.getEntry(name))) {
            return Util.readAll(in);
        }
    }

    private static byte[] jar(String preamble, String comment, int method) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.write(bytes(preamble));
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            put(out, "dir/data.txt", CONTENT, method);
            put(out, "dir/", new byte[0], ZipEntry.STORED);
            put(out, "\u00e4.txt", OTHER, method);
            out.setComment(comment);
        }

        return bytes.toByteArray();
    }

    private static void put(ZipOutputStream out, String name, byte[] content, int method)
            throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setMethod(method);
        if (method == ZipEntry.STORED) {
            CRC32 checksum = new CRC32();
            checksum.update(content);
            entry.setSize(content.length);
            entry.setCrc(checksum.getValue());
        }
        out.putNextEntry(entry);
        out.write(content);
        out.closeEntry();
    }

    /** Moves the sizes and offsets of the central directory to the zip64 records. */
    private static byte[] zip64(byte[] jar) {
        ByteBuffer in = ByteBuffer.wrap(jar).order(ByteOrder.LITTLE_ENDIAN);
        int end = jar.length - END_LENGTH;
        int count = in.getShort(end + 10);
        int start = in.getInt(end + 16);
        ByteBuffer out = ByteBuffer.allocate(jar.length + 1000).order(ByteOrder.LITTLE_ENDIAN);
        out.put(jar, 0, start);

        for (int central = start; central < end; ) {
            int nameLength = in.getShort(central + 28);
            int header = out.position();
            out.put(jar, central, CENTRAL_LENGTH + nameLength);
            out.putShort((short) 1).putShort((short) 24);
            out.putLong(in.getInt(central + 24)).putLong(in.getInt(central + 20));
            out.putLong(in.getInt(central + 42));
            out.putInt(header + 20, -1).putInt(header + 24, -1).putInt(header + 42, -1);
            out.putShort(header + 30, (short) 28);
            central += CENTRAL_LENGTH + nameLength + in.getShort(central + 30);
        }

        int end64 = out.position();
        out.putInt(0x06064b50).putLong(44).putShort((short) 45).putShort((short) 45);
        out.putInt(0).putInt(0).putLong(count).putLong(count);
        out.putLong(end64 - start).putLong(start);
        out.putInt(0x07064b50).putInt(0).putLong(end64).putInt(1);
        out.putInt(0x06054b50).putInt(0).putShort((short) count).putShort((short) count);
        out.putInt(-1).putInt(-1).putShort((short) 0);

        return Arrays.copyOf(out.array(), out.position());
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
