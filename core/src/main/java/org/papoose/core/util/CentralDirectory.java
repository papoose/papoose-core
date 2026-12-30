// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;

/**
 * Reads the entries that the central directory of a JAR file gives, as {@link
 * java.util.zip.ZipFile} does. The class reads the JAR file only from memory. It does not use a
 * file.
 *
 * <p>Instances are safe for concurrent use if nothing changes the content of the JAR file.
 */
public final class CentralDirectory {
    private static final long ZIP64_MARKER = 0xFFFFFFFFL;
    private static final int ZIP64_COUNT_MARKER = 0xFFFF;

    private static final int END_SIGNATURE = 0x06054b50;
    private static final int END_LENGTH = 22;
    private static final int END_COUNT = 10;
    private static final int END_CENTRAL_SIZE = 12;
    private static final int END_CENTRAL_OFFSET = 16;
    private static final int END_COMMENT_LENGTH = 20;

    private static final int LOCATOR_SIGNATURE = 0x07064b50;
    private static final int LOCATOR_LENGTH = 20;
    private static final int LOCATOR_END64_OFFSET = 8;

    private static final int END64_SIGNATURE = 0x06064b50;
    private static final int END64_LENGTH = 56;
    private static final int END64_COUNT = 32;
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
    private final List<Entry> entries = new ArrayList<>();
    private long preamble;

    private CentralDirectory(byte[] jar) {
        this.jar = jar;
        this.buffer = ByteBuffer.wrap(jar).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Reads the central directory of a JAR file. This method does not read the content of the
     * entries.
     *
     * @param jar the content of the JAR file
     * @return the central directory
     * @throws IOException if the content has no valid central directory
     */
    public static CentralDirectory read(byte[] jar) throws IOException {
        CentralDirectory directory = new CentralDirectory(jar);
        try {
            directory.readEntries();
        } catch (IndexOutOfBoundsException e) {
            throw new IOException("Central directory is not valid", e);
        }

        return directory;
    }

    /**
     * Returns the entries in the order of the central directory. Directories are in the result.
     * More than one entry can have the same name.
     *
     * @return the entries, as an unmodifiable list
     */
    public List<Entry> getEntries() {
        return Collections.unmodifiableList(entries);
    }

    private void readEntries() throws IOException {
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
        preamble = central - centralOffset;

        while (central < centralEnd) {
            if (buffer.getInt(central) != CENTRAL_SIGNATURE) {
                throw new ZipException("Central directory is not valid");
            }

            int nameLength = unsignedShort(central + CENTRAL_NAME_LENGTH);
            int nameStart = central + CENTRAL_LENGTH;
            String name = new String(jar, nameStart, nameLength, StandardCharsets.UTF_8);
            entries.add(new Entry(name, central));

            central =
                    nameStart
                            + nameLength
                            + unsignedShort(central + CENTRAL_EXTRA_LENGTH)
                            + unsignedShort(central + CENTRAL_COMMENT_LENGTH);
        }

        if (central != centralEnd) {
            throw new ZipException("Central directory is not valid");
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
     * locator is immediately before the end record. A zip64 end record that does not agree with the
     * end record does not apply.
     */
    private int findEnd64(int end) {
        int locator = end - LOCATOR_LENGTH;
        if (!hasSignature(locator, LOCATOR_SIGNATURE)) {
            return -1;
        }

        long offset = buffer.getLong(locator + LOCATOR_END64_OFFSET);
        boolean found =
                offset <= jar.length - END64_LENGTH && hasSignature(offset, END64_SIGNATURE);

        return found && agrees(end, (int) offset) ? (int) offset : -1;
    }

    /**
     * Tells if the values of the end record agree with the zip64 end record. A value with the zip64
     * marker agrees with all values.
     */
    private boolean agrees(int end, int end64) {
        long size = unsignedInt(end + END_CENTRAL_SIZE);
        long offset = unsignedInt(end + END_CENTRAL_OFFSET);
        int count = unsignedShort(end + END_COUNT);

        return (size == ZIP64_MARKER || size == buffer.getLong(end64 + END64_CENTRAL_SIZE))
                && (offset == ZIP64_MARKER
                        || offset == buffer.getLong(end64 + END64_CENTRAL_OFFSET))
                && (count == ZIP64_COUNT_MARKER || count == buffer.getLong(end64 + END64_COUNT));
    }

    /**
     * Reads the content of an entry. The central directory gives the method, the size and the
     * checksum. The local header gives only the start of the data.
     */
    private byte[] readContent(int central) throws IOException {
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

    /** An entry of the central directory. */
    public final class Entry {
        private final String name;
        private final int central;

        private Entry(String name, int central) {
            this.name = name;
            this.central = central;
        }

        /**
         * Returns the name of the entry.
         *
         * @return the name in the central directory. The name of a directory ends with {@code /}.
         */
        public String getName() {
            return name;
        }

        /**
         * Reads the content of the entry.
         *
         * @return the content
         * @throws IOException if the content cannot be read, or if it does not agree with the
         *     checksum in the central directory
         */
        public byte[] readContent() throws IOException {
            try {
                return CentralDirectory.this.readContent(central);
            } catch (IndexOutOfBoundsException e) {
                throw new IOException("Entry is not valid " + name, e);
            }
        }
    }
}
