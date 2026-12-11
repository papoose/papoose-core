// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import org.osgi.framework.BundleException;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Static methods that create, delete, and open files and directories. */
public class FileUtils {
    private static final String CLASS_NAME = FileUtils.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);

    /**
     * Creates the directories of a file path below a root directory. This method ignores the part
     * of the path after the last separator.
     *
     * @param root the root directory
     * @param path the file path
     * @param regex the separator character of the path
     * @return the result of {@link File#mkdirs()} for the last directory
     */
    public static boolean buildDirectoriesFromFilePath(File root, String path, char regex) {
        int lastIndex = Math.max(0, path.lastIndexOf(regex));

        return buildDirectories(root, path.substring(0, lastIndex), regex);
    }

    /**
     * Creates the directories of a path below a root directory.
     *
     * @param root the root directory
     * @param path the directory path
     * @param regex the separator character of the path
     * @return the result of {@link File#mkdirs()} for the last directory
     */
    public static boolean buildDirectories(File root, String path, char regex) {
        for (String directory : path.split(String.valueOf(regex))) {
            root = new File(root, directory);
        }
        return root.mkdirs();
    }

    /**
     * Returns a file below a root directory. Each element adds one level to the path. This method
     * uses the string form of each element.
     *
     * @param root the root directory
     * @param elements the path elements, in order
     * @return the file that the root and the elements identify
     */
    public static File buildPath(File root, Object... elements) {
        for (Object element : elements) {
            root = new File(root, element.toString());
        }
        return root;
    }

    /**
     * Deletes a file. If the file is a directory, this method first deletes its contents. This
     * method does not delete the contents of a directory that a symbolic link refers to.
     *
     * @param file the file or directory to delete
     * @return {@code true} if all deletions succeeded, otherwise {@code false}
     */
    public static boolean delete(File file) {
        boolean result = true;

        try {
            if (!isSymlink(file) && file.isDirectory()) {
                if (LOGGER.isLoggable(Level.FINE)) {
                    LOGGER.fine(file + " is a directory");
                }
                File[] children = file.listFiles();
                if (children != null) {
                    for (File f : children) {
                        result &= delete(f);
                    }
                }
            }
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Unable to test if file is symlink: " + file, e);
            result = false;
        }

        result &= file.delete();

        return result;
    }

    /**
     * Opens an input stream on a file.
     *
     * @param file the file to open
     * @return an input stream on the file
     * @throws BundleException if the file is not found
     */
    public static InputStream safeStream(File file) throws BundleException {
        try {
            return new FileInputStream(file);
        } catch (FileNotFoundException ioe) {
            throw new BundleException("Unable to obtain input stream", ioe);
        }
    }

    /**
     * Determines whether the specified file is a link rather than an actual file. Will not return
     * true if there is a symlink anywhere in the path, only if the specific file is.
     *
     * @param file the file to check
     * @return true iff the file is a symlink
     * @throws IOException if an IO error occurs while checking the file
     */
    public static boolean isSymlink(File file) throws IOException {
        if (file == null) {
            throw new IllegalArgumentException("File must not be null");
        }

        File fileInCanonicalDir;
        if (file.getParent() == null) {
            fileInCanonicalDir = file;
        } else {
            File canonicalDir = file.getParentFile().getCanonicalFile();
            fileInCanonicalDir = new File(canonicalDir, file.getName());
        }

        return !fileInCanonicalDir.getCanonicalFile().equals(fileInCanonicalDir.getAbsoluteFile());
    }

    private FileUtils() {}
}
