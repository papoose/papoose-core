// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

import org.papoose.core.util.JarDigests;
import org.papoose.core.util.Util;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.CRC32;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;

/**
 * Records the digests of the entries of a nested JAR file. The class reads only the verified
 * content in memory. It does not use a file.
 *
 * <p>The entries are the entries of the central directory, as for {@link java.util.zip.ZipFile}.
 */
final class NestedJarDigests {
    private static final Logger LOGGER = Logger.getLogger(NestedJarDigests.class.getName());
    private static final long ZIP64_MARKER = 0xFFFFFFFFL;

    private static final int END_SIGNATURE = 0x06054b50;
    private static final int END_LENGTH = 22;
    private static final int END_CENTRAL_SIZE = 12;
    private static final int END_CENTRAL_OFFSET = 16;
    private static final int END_COMMENT_LENGTH = 20;

    private static final int LOCATOR_SIGNATURE = 0x07064b50;
    private static final int LOCATOR_LENGTH = 20;
    private static final int LOCATOR_END64_OFFSET = 8;

    private static final int END64_SIGNATURE = 0x06064b50;
    private static final int END64_LENGTH = 56;
    private static final int END64_CENTRAL_SIZE = 40;
    private static final int END64_CENTRAL_OFFSET = 48;

    private static final int CENTRAL_SIGNATURE = 0x02014b50;
    private static final int CENTRAL_LENGTH = 46;
    private static final int CENTRAL_METHOD = 10;
    private static final int CENTRAL_CHECKSUM = 16;
    private static final int CENTRAL_COMPRESSED_SIZE = 20;
    private static final int CENTRAL_SIZE = 24;
    private static final int CENTRAL_NAME_LENGTH = 28;
    private static final int CENTRAL_EXTRA_LENGTH = 30;
    private static final int CENTRAL_COMMENT_LENGTH = 32;
    private static final int CENTRAL_LOCAL_OFFSET = 42;

    private static final int ZIP64_EXTRA_ID = 1;
    private static final int[] ZIP64_FIELDS = {
        CENTRAL_SIZE, CENTRAL_COMPRESSED_SIZE, CENTRAL_LOCAL_OFFSET
    };

    private static final int LOCAL_SIGNATURE = 0x04034b50;
    private static final int LOCAL_LENGTH = 30;
    private static final int LOCAL_NAME_LENGTH = 26;
    private static final int LOCAL_EXTRA_LENGTH = 28;

    private final byte[] jar;
    private final ByteBuffer buffer;
    private final JarDigests digests = new JarDigests();

    private NestedJarDigests(byte[] jar) {
        this.jar = jar;
        this.buffer = ByteBuffer.wrap(jar).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Records the digests of the entries of a JAR file. The result does not contain directories or
     * damaged entries. An entry is damaged if its content cannot be read, or if its content does
     * not agree with its checksum. If two entries have the same name, the last one applies.
     *
     * @param jar the verified content of the JAR file
     * @return the digests of the intact entries
     * @throws IOException if the content has no valid central directory
     */
    static JarDigests of(byte[] jar) throws IOException {
        NestedJarDigests nested = new NestedJarDigests(jar);
        try {
            nested.recordEntries();
        } catch (IndexOutOfBoundsException e) {
            throw new IOException("Central directory is not valid", e);
        }

        return nested.digests;
    }

    private void recordEntries() throws IOException {
        int end = findEnd();
        long centralSize = unsignedInt(end + END_CENTRAL_SIZE);
        long centralOffset = unsignedInt(end + END_CENTRAL_OFFSET);
        long centralEnd = end;

        int end64 = findEnd64(end);
        if (end64 >= 0) {
            centralSize = buffer.getLong(end64 + END64_CENTRAL_SIZE);
            centralOffset = buffer.getLong(end64 + END64_CENTRAL_OFFSET);
            centralEnd = end64;
        }

        int central = position(centralEnd - centralSize);
        long preamble = central - centralOffset;

        Map<String, Integer> lastEntries = new HashMap<>();
        while (central < centralEnd) {
            if (buffer.getInt(central) != CENTRAL_SIGNATURE) {
                throw new ZipException("Central directory is not valid");
            }

            int nameLength = unsignedShort(central + CENTRAL_NAME_LENGTH);
            int nameStart = central + CENTRAL_LENGTH;
            String name = new String(jar, nameStart, nameLength, StandardCharsets.UTF_8);
            if (!name.endsWith("/")) {
                lastEntries.put(name, central);
            }

            central =
                    nameStart
                            + nameLength
                            + unsignedShort(central + CENTRAL_EXTRA_LENGTH)
                            + unsignedShort(central + CENTRAL_COMMENT_LENGTH);
        }

        for (Map.Entry<String, Integer> entry : lastEntries.entrySet()) {
            record(entry.getKey(), entry.getValue(), preamble);
        }
    }

    /**
     * Returns the position of the end record. If the comment of the record does not end at the end
     * of the JAR file, the record must refer to a central directory and a local header.
     */
    private int findEnd() throws IOException {
        for (int end = jar.length - END_LENGTH; end >= 0; end--) {
            if (buffer.getInt(end) != END_SIGNATURE) {
                continue;
            }

            int commentLength = unsignedShort(end + END_COMMENT_LENGTH);
            long central = end - unsignedInt(end + END_CENTRAL_SIZE);
            long local = central - unsignedInt(end + END_CENTRAL_OFFSET);
            if (end + END_LENGTH + commentLength == jar.length
                    || hasSignature(central, CENTRAL_SIGNATURE)
                            && hasSignature(local, LOCAL_SIGNATURE)) {
                return end;
            }
        }

        throw new ZipException("End record is missing");
    }

    /**
     * Returns the position of the zip64 end record, or {@code -1} if the JAR file has none. The
     * locator is immediately before the end record.
     */
    private int findEnd64(int end) {
        int locator = end - LOCATOR_LENGTH;
        if (locator < END64_LENGTH || buffer.getInt(locator) != LOCATOR_SIGNATURE) {
            return -1;
        }

        // The offset in the locator does not include the length of a preamble.
        int adjacent = locator - END64_LENGTH;
        if (buffer.getInt(adjacent) == END64_SIGNATURE) {
            return adjacent;
        }

        long offset = buffer.getLong(locator + LOCATOR_END64_OFFSET);
        boolean inside = offset >= 0 && offset < adjacent;

        return inside && buffer.getInt((int) offset) == END64_SIGNATURE ? (int) offset : -1;
    }

    private void record(String name, int central, long preamble) {
        try {
            byte[] content = read(central, preamble);
            digests.add(name, content);
        } catch (IOException | IndexOutOfBoundsException e) {
            LOGGER.log(Level.FINE, "Entry of a nested jar is damaged " + name, e);
        }
    }

    /**
     * Reads the content of an entry. The central directory gives the method, the size and the
     * checksum. The local header gives only the start of the data.
     */
    private byte[] read(int central, long preamble) throws IOException {
        long compressedSize = field(central, CENTRAL_COMPRESSED_SIZE);
        long local = preamble + field(central, CENTRAL_LOCAL_OFFSET);
        if (!hasSignature(local, LOCAL_SIGNATURE)) {
            throw new ZipException("Local header is missing");
        }

        int header = (int) local;
        int start =
                header
                        + LOCAL_LENGTH
                        + unsignedShort(header + LOCAL_NAME_LENGTH)
                        + unsignedShort(header + LOCAL_EXTRA_LENGTH);
        if (compressedSize < 0 || start > jar.length) {
            throw new ZipException("Data is outside the jar");
        }

        int length = (int) Math.min(compressedSize, jar.length - start);
        InputStream data = new ByteArrayInputStream(jar, start, length);
        int method = unsignedShort(central + CENTRAL_METHOD);
        byte[] content;
        if (method == ZipEntry.STORED) {
            content = Util.readAll(data);
        } else if (method == ZipEntry.DEFLATED) {
            content = inflate(data);
        } else {
            throw new ZipException("Compression method is unknown " + method);
        }

        CRC32 checksum = new CRC32();
        checksum.update(content, 0, content.length);
        if (checksum.getValue() != unsignedInt(central + CENTRAL_CHECKSUM)) {
            throw new ZipException("Checksum is wrong");
        }

        return content;
    }

    private static byte[] inflate(InputStream data) throws IOException {
        // An inflater without a header needs one more byte after the data.
        InputStream padding = new ByteArrayInputStream(new byte[1]);
        Inflater inflater = new Inflater(true);
        try (InputStream in =
                new InflaterInputStream(new SequenceInputStream(data, padding), inflater)) {
            return Util.readAll(in);
        } finally {
            inflater.end();
        }
    }

    /**
     * Returns a size or an offset of a central directory entry. If the field has the zip64 marker,
     * the value comes from the zip64 extra field.
     */
    private long field(int central, int position) {
        long value = unsignedInt(central + position);
        if (value != ZIP64_MARKER) {
            return value;
        }

        int extra = central + CENTRAL_LENGTH + unsignedShort(central + CENTRAL_NAME_LENGTH);
        int extraEnd = extra + unsignedShort(central + CENTRAL_EXTRA_LENGTH);
        while (extra + 4 <= extraEnd) {
            if (unsignedShort(extra) == ZIP64_EXTRA_ID) {
                // The extra field has a value only for each field that has the marker.
                int index = extra + 4;
                for (int field : ZIP64_FIELDS) {
                    if (field == position) {
                        return buffer.getLong(index);
                    }
                    if (unsignedInt(central + field) == ZIP64_MARKER) {
                        index += 8;
                    }
                }
            }
            extra += 4 + unsignedShort(extra + 2);
        }

        return value;
    }

    private boolean hasSignature(long position, int signature) {
        return position >= 0
                && position <= jar.length - 4
                && buffer.getInt((int) position) == signature;
    }

    private int unsignedShort(int position) {
        return buffer.getShort(position) & 0xFFFF;
    }

    private long unsignedInt(int position) {
        return buffer.getInt(position) & 0xFFFFFFFFL;
    }

    private int position(long value) throws IOException {
        if (value < 0 || value > jar.length) {
            throw new ZipException("Position is outside the jar");
        }

        return (int) value;
    }
}
