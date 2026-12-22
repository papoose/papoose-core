// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Reads the signed jar fixtures of the tests and makes changed copies of them. The copies keep the
 * bytes of each entry that the change does not touch.
 */
final class SignedJars {
    private SignedJars() {}

    /**
     * Reads a test resource.
     *
     * @param name the name of the resource, relative to the root of the class path
     * @return the bytes of the resource
     * @throws IOException if the resource cannot be read
     */
    static byte[] resource(String name) throws IOException {
        try (InputStream in = SignedJars.class.getClassLoader().getResourceAsStream(name)) {
            if (in == null) {
                throw new IOException("Missing test resource " + name);
            }

            return readAll(in);
        }
    }

    /**
     * Writes bytes to a new file in a directory.
     *
     * @param directory the directory of the file
     * @param jar the bytes to write
     * @return the file
     * @throws IOException if the file cannot be written
     */
    static File write(File directory, byte[] jar) throws IOException {
        File file = File.createTempFile("signed", ".jar", directory);
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(jar);
        }

        return file;
    }

    /**
     * Moves entries to the end of a jar, in the given order.
     *
     * @param jar the bytes of the jar
     * @param names the names of the entries to move
     * @return the bytes of the changed jar
     * @throws IOException if the jar cannot be read or written
     */
    static byte[] moveToEnd(byte[] jar, String... names) throws IOException {
        Map<String, byte[]> entries = entries(jar);

        for (String name : names) {
            byte[] content = entries.remove(name);
            entries.put(name, content);
        }

        return toJar(entries);
    }

    /**
     * Replaces the content of an entry of a jar. The entry keeps its position.
     *
     * @param jar the bytes of the jar
     * @param name the name of the entry
     * @param content the new content of the entry
     * @return the bytes of the changed jar
     * @throws IOException if the jar cannot be read or written
     */
    static byte[] replace(byte[] jar, String name, byte[] content) throws IOException {
        Map<String, byte[]> entries = entries(jar);
        entries.put(name, content);

        return toJar(entries);
    }

    /**
     * Adds an entry at the end of a jar.
     *
     * @param jar the bytes of the jar
     * @param name the name of the new entry
     * @param content the content of the new entry
     * @return the bytes of the changed jar
     * @throws IOException if the jar cannot be read or written
     */
    static byte[] add(byte[] jar, String name, byte[] content) throws IOException {
        Map<String, byte[]> entries = entries(jar);
        entries.put(name, content);

        return toJar(entries);
    }

    /**
     * Appends text to the {@code META-INF/MANIFEST.MF} entry of a jar.
     *
     * @param jar the bytes of the jar
     * @param text the text to append, in UTF-8
     * @return the bytes of the changed jar
     * @throws IOException if the jar cannot be read or written
     */
    static byte[] appendToManifest(byte[] jar, String text) throws IOException {
        Map<String, byte[]> entries = entries(jar);
        String manifest =
                new String(entries.get("META-INF/MANIFEST.MF"), StandardCharsets.UTF_8) + text;
        entries.put("META-INF/MANIFEST.MF", manifest.getBytes(StandardCharsets.UTF_8));

        return toJar(entries);
    }

    /**
     * Returns the content of an entry of a jar.
     *
     * @param jar the bytes of the jar
     * @param name the name of the entry
     * @return the content of the entry, or {@code null} if the jar has no such entry
     * @throws IOException if the jar cannot be read
     */
    static byte[] entry(byte[] jar, String name) throws IOException {
        return entries(jar).get(name);
    }

    /**
     * Changes the name of an entry in its local header only. The central directory keeps the old
     * name. A reader of the local headers in stream order sees the new name. A reader of the
     * central directory sees the old name.
     *
     * @param jar the bytes of the jar
     * @param centralName the name of the entry in the central directory
     * @param localName the new name in the local header. It has the same length in UTF-8 as {@code
     *     centralName}.
     * @return the bytes of the changed jar
     */
    static byte[] renameInLocalHeader(byte[] jar, String centralName, String localName) {
        byte[] from = centralName.getBytes(StandardCharsets.UTF_8);
        byte[] to = localName.getBytes(StandardCharsets.UTF_8);
        if (from.length != to.length) {
            throw new IllegalArgumentException("Names have different lengths");
        }

        byte[] result = jar.clone();
        int position = indexOf(result, from);
        if (position < 0) {
            throw new IllegalArgumentException("Missing entry " + centralName);
        }
        System.arraycopy(to, 0, result, position, to.length);

        return result;
    }

    private static int indexOf(byte[] data, byte[] pattern) {
        for (int i = 0; i + pattern.length <= data.length; i++) {
            boolean found = true;
            for (int j = 0; j < pattern.length && found; j++) {
                found = data[i + j] == pattern[j];
            }
            if (found) {
                return i;
            }
        }

        return -1;
    }

    private static Map<String, byte[]> entries(byte[] jar) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(jar))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                entries.put(entry.getName(), readAll(in));
            }
        }

        return entries;
    }

    private static byte[] toJar(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                out.putNextEntry(new ZipEntry(entry.getKey()));
                out.write(entry.getValue());
                out.closeEntry();
            }
        }

        return bytes.toByteArray();
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = in.read(buffer)) != -1) {
            out.write(buffer, 0, count);
        }

        return out.toByteArray();
    }
}
