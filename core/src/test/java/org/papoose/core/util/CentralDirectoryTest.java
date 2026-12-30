// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Tests that {@link CentralDirectory} gives the same entries as {@link ZipFile}. */
public class CentralDirectoryTest {
    private static final int END_LENGTH = 22;
    private static final int CENTRAL_LENGTH = 46;

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void zip64RecordThatDoesNotAgreeWithEndRecordIsIgnored() throws Exception {
        byte[] jar = jarWithTwoDirectories();

        assertEquals(Collections.singletonList("a"), names(jar));
        assertEquals(zipFileNames(jar), names(jar));
    }

    @Test
    public void zip64RecordThatLocatorDoesNotGiveIsIgnored() throws Exception {
        byte[] jar = jarWithTwoDirectories();
        ByteBuffer buffer = ByteBuffer.wrap(jar).order(ByteOrder.LITTLE_ENDIAN);
        int end = jar.length - END_LENGTH;
        int end64 = end - 76;
        buffer.putLong(end64 + 40, buffer.getInt(end + 12));
        buffer.putLong(end64 + 48, buffer.getInt(end + 16));
        buffer.putLong(end - 12, 5);

        assertEquals(zipFileNames(jar), names(jar));
    }

    @Test
    public void zip64RecordInCommentOfEndRecordIsUsed() throws Exception {
        byte[] jar = jar();
        int end = jar.length - END_LENGTH;
        int start = ByteBuffer.wrap(jar).order(ByteOrder.LITTLE_ENDIAN).getInt(end + 16);
        int length = end - start;
        ByteBuffer out = ByteBuffer.allocate(jar.length + 300).order(ByteOrder.LITTLE_ENDIAN);
        out.put(jar, 0, end);
        int locator = out.position();
        out.putInt(0x07064b50).putInt(0).putLong(0).putInt(1);
        int newEnd = out.position();
        out.put(jar, end, END_LENGTH);
        out.putInt(newEnd + 12, -1).putInt(newEnd + 16, -1);
        int hidden = out.position();
        out.put(jar, start, length);
        out.put(hidden + CENTRAL_LENGTH, (byte) 'b');
        int end64 = out.position();
        putEnd64(out, length, hidden);
        out.putLong(locator + 8, end64);
        out.putShort(newEnd + 20, (short) (out.position() - hidden));
        byte[] result = Arrays.copyOf(out.array(), out.position());

        assertEquals(Collections.singletonList("b"), names(result));
        assertEquals(zipFileNames(result), names(result));
    }

    @Test
    public void directoryThatDoesNotEndAtEndRecordIsRejected() throws Exception {
        byte[] jar = jar();
        int central = ByteBuffer.wrap(jar).order(ByteOrder.LITTLE_ENDIAN).getInt(jar.length - 6);
        jar[central + 32] = 5;

        try {
            CentralDirectory.read(jar);
            fail("The central directory is accepted");
        } catch (IOException ioe) {
            // The last header of the central directory ends after the end record starts.
        }
    }

    /**
     * Returns a JAR file with two central directories. The end record gives an entry {@code a}. The
     * zip64 end record gives an entry {@code b}. The extra field of {@code a} contains the header
     * of {@code b} and the zip64 records.
     */
    private static byte[] jarWithTwoDirectories() throws IOException {
        byte[] jar = jar();
        int end = jar.length - END_LENGTH;
        int start = ByteBuffer.wrap(jar).order(ByteOrder.LITTLE_ENDIAN).getInt(end + 16);
        int length = end - start;
        ByteBuffer out = ByteBuffer.allocate(jar.length + 200).order(ByteOrder.LITTLE_ENDIAN);
        out.put(jar, 0, end);

        int extra = out.position();
        out.putShort((short) 0x7777).putShort((short) 0);
        int hidden = out.position();
        out.put(jar, start, length);
        out.put(hidden + CENTRAL_LENGTH, (byte) 'b');
        int end64 = out.position();
        putEnd64(out, length, hidden);
        out.putInt(0x07064b50).putInt(0).putLong(end64).putInt(1);

        int newEnd = out.position();
        out.putShort(extra + 2, (short) (newEnd - hidden));
        out.putShort(start + 30, (short) (newEnd - extra));
        out.put(jar, end, END_LENGTH);
        out.putInt(newEnd + 12, newEnd - start);

        return Arrays.copyOf(out.array(), out.position());
    }

    private static void putEnd64(ByteBuffer out, int length, int start) {
        out.putInt(0x06064b50).putLong(44).putShort((short) 45).putShort((short) 45);
        out.putInt(0).putInt(0).putLong(1).putLong(1).putLong(length).putLong(start);
    }

    private static List<String> names(byte[] jar) throws IOException {
        return CentralDirectory.read(jar).getEntries().stream()
                .map(CentralDirectory.Entry::getName)
                .collect(Collectors.toList());
    }

    private static byte[] jar() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            out.putNextEntry(new ZipEntry("a"));
            out.write(1);
            out.closeEntry();
        }

        return bytes.toByteArray();
    }

    private List<String> zipFileNames(byte[] jar) throws IOException {
        File file = SignedJars.write(folder.getRoot(), jar);
        try (ZipFile zip = new ZipFile(file)) {
            return zip.stream().map(ZipEntry::getName).collect(Collectors.toList());
        }
    }
}
