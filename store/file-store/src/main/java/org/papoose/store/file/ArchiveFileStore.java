// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

import org.apache.xbean.classloader.AbstractResourceHandle;
import org.apache.xbean.classloader.AbstractUrlResourceLocation;
import org.apache.xbean.classloader.ResourceHandle;
import org.apache.xbean.classloader.ResourceLocation;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.InvalidSyntaxException;
import org.papoose.core.AbstractArchiveStore;
import org.papoose.core.L18nResourceBundle;
import org.papoose.core.Papoose;
import org.papoose.core.UrlUtils;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.util.FileUtils;
import org.papoose.core.util.JarDigests;
import org.papoose.core.util.SecurityUtils;
import org.papoose.core.util.Util;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.SoftReference;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.AccessController;
import java.security.PrivilegedAction;
import java.security.PrivilegedActionException;
import java.security.PrivilegedExceptionAction;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarInputStream;
import java.util.jar.Manifest;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;

/** */
class ArchiveFileStore extends AbstractArchiveStore {
    private static final Logger LOGGER = Logger.getLogger(ArchiveFileStore.class.getName());
    private static final String ARCHIVE_JAR_NAME = "archive.jar";
    private static final String TEMP_NAME = "tmp";
    private final List<ResourceLocation> resourceLocations = new ArrayList<>();
    private final Map<String, ResourceLocation> path2locations = new HashMap<>();
    private final File archiveRoot;
    private final File tmp;
    private final JarFile archive;
    private final URL codeSource;
    private final Object nativeCodeLock = new Object();
    private SortedSet<NativeCodeDescription> nativeCodeDescriptions = new TreeSet<>();
    private final Object signerLock = new Object();
    private transient Certificate[] certificates;
    private transient List<List<X509Certificate>> signerChains;
    private transient JarDigests archiveDigests;

    ArchiveFileStore(Papoose framework, long bundleId, int generaton, File archiveRoot)
            throws BundleException {
        this(
                framework,
                bundleId,
                generaton,
                archiveRoot,
                FileUtils.safeStream(new File(archiveRoot, ARCHIVE_JAR_NAME)));
    }

    ArchiveFileStore(
            Papoose framework,
            long bundleId,
            int generaton,
            File archiveRoot,
            InputStream inputStream)
            throws BundleException {
        super(framework, bundleId, generaton, loadAndProvideAttributes(archiveRoot, inputStream));

        this.archiveRoot = archiveRoot;

        try {
            // A JarFile that verifies signatures throws a SecurityException for a changed entry.
            this.archive = new JarFile(new File(archiveRoot, ARCHIVE_JAR_NAME), false);
            this.codeSource =
                    UrlUtils.generateCodeSourceUrl(
                            getFrameworkName(), getBundleId(), "", generaton);

            assert this.codeSource != null;

            this.tmp = new File(archiveRoot, TEMP_NAME);

            if (!tmp.exists() && !tmp.mkdirs()) {
                throw new BundleException("Unable to create temp directory: " + tmp);
            }

            FileUtils.delete(tmp);

            for (String element : getBundleClassPath()) {
                registerClassPathElement(element);
            }
        } catch (IOException ioe) {
            throw new BundleException("Unable to create jar file", ioe);
        }
    }

    /**
     * Sets the selected native code clause. Each path of each description must name a file entry of
     * the archive. If the archive is signed, the signer check must verify this entry. A leading
     * {@code /} of a path is ignored.
     *
     * @param nativeCodeDescriptions the selected clause, or an empty set
     * @throws BundleException with the type {@link BundleException#NATIVECODE_ERROR} if a path does
     *     not name a file entry of the archive, or if the signer check did not verify the entry
     */
    public void assignNativeCodeDescriptions(
            SortedSet<NativeCodeDescription> nativeCodeDescriptions) throws BundleException {
        for (NativeCodeDescription description : nativeCodeDescriptions) {
            for (String path : description.getPaths()) {
                JarEntry entry = nativeCodeEntry(path);
                if (entry == null || entry.isDirectory() || isUnverified(entry)) {
                    throw new BundleException(
                            "Native code library " + path + " cannot be found.",
                            BundleException.NATIVECODE_ERROR);
                }
            }
        }

        synchronized (nativeCodeLock) {
            this.nativeCodeDescriptions = nativeCodeDescriptions;
        }
    }

    private JarEntry nativeCodeEntry(String path) {
        String name = path.startsWith("/") ? path.substring(1) : path;

        return findEntry(name);
    }

    /**
     * {@inheritDoc}
     *
     * <p>If the archive is signed, and the signer check did not verify a nested JAR, the result is
     * {@code null}.
     */
    @Override
    public ResourceLocation registerClassPathElement(String path) throws BundleException {
        if (path2locations.containsKey(path)) {
            return path2locations.get(path);
        }

        ResourceLocation result = null;
        if (".".equals(path.trim())) {
            result = new BundleDirectoryResourceLocation("", resourceLocations.size());
            resourceLocations.add(result);
            path2locations.put(path, result);
        } else {
            JarEntry entry = findEntry(path);
            if (entry == null) {
                if (hasVerifiedEntryBelow(path)) {
                    result = new BundleDirectoryResourceLocation(path, resourceLocations.size());
                }
            } else if (entry.isDirectory()) {
                result = new BundleDirectoryResourceLocation(path, resourceLocations.size());
            } else if (!isUnverified(entry)) {
                result = new BundleJarResourceLocation(entry, resourceLocations.size());
            }

            if (result != null) {
                resourceLocations.add(result);
                path2locations.put(path, result);
            }
        }

        return result;
    }

    /**
     * Returns whether the archive has an entry below a directory path. The archive does not need a
     * directory entry for the path. If the archive is signed, the signer check must verify an entry
     * below the path.
     *
     * @param path the directory path, with or without a trailing {@code /}
     * @return {@code true} if the name of such an entry starts with the path and {@code /}
     */
    private boolean hasVerifiedEntryBelow(String path) {
        String prefix = path.endsWith("/") ? path : path + "/";

        Enumeration<JarEntry> entries = archive.entries();
        while (entries.hasMoreElements()) {
            JarEntry entry = entries.nextElement();
            if (entry.getName().startsWith(prefix)) {
                JarDigests digests = getArchiveDigests();

                return digests == null || digests.containsEntryIn(prefix);
            }
        }

        return false;
    }

    /**
     * Returns the absolute path of a file that holds a native library of the selected native code
     * clause. The method uses the first path of the clause, in header order, whose file name is a
     * file name of the library. {@link #libraryNames(String, String)} gives the file names, with
     * the extensions of the {@code org.osgi.framework.library.extensions} framework property. The
     * method copies the archive entry to a file below the temporary directory of the archive store,
     * if the file does not exist.
     *
     * @param libname the name of the library
     * @return the absolute path of the file, or {@code null} if no path of the selected clause
     *     matches, if the name of the entry resolves to a file outside the temporary directory, or
     *     if the copy of the entry fails
     */
    public String loadLibrary(String libname) {
        String extensions =
                (String) getFramework().getProperty(Constants.FRAMEWORK_LIBRARY_EXTENSIONS);
        List<String> names = libraryNames(libname, extensions);

        synchronized (nativeCodeLock) {
            for (NativeCodeDescription description : nativeCodeDescriptions) {
                for (String path : description.getPaths()) {
                    String fileName = path.substring(path.lastIndexOf('/') + 1);
                    if (names.contains(fileName)) {
                        return extractLibrary(path);
                    }
                }
            }
        }
        return null;
    }

    private String extractLibrary(String path) {
        assert Thread.holdsLock(nativeCodeLock);

        JarEntry entry = nativeCodeEntry(path);
        String name = entry.getName();
        PrivilegedExceptionAction<String> action =
                () -> {
                    File file = new File(tmp, Util.strip(name));
                    requireBelowTmp(file);

                    if (!file.exists()) {
                        FileUtils.buildDirectoriesFromFilePath(tmp, name, '/');
                        copyEntry(entry, file);
                    }
                    return file.getAbsolutePath();
                };

        try {
            return AccessController.doPrivileged(action);
        } catch (PrivilegedActionException pae) {
            LOGGER.log(Level.WARNING, "Unable to extract native library " + path, pae.getCause());
            return null;
        }
    }

    private void requireBelowTmp(File file) throws IOException {
        Path root = tmp.getCanonicalFile().toPath();
        Path target = file.getCanonicalFile().toPath();

        if (!target.startsWith(root)) {
            throw new IOException("Path is outside the temporary directory: " + file);
        }
    }

    private void copyEntry(JarEntry entry, File file) throws IOException {
        try (InputStream in = openEntry(entry);
                OutputStream out = new FileOutputStream(file)) {
            Util.copy(in, out);
        } catch (IOException ioe) {
            if (file.exists() && !file.delete()) {
                LOGGER.log(Level.WARNING, "Unable to delete partial native library " + file);
            }
            throw ioe;
        }
    }

    /**
     * Returns the file names of a native library. The first name is the name that {@link
     * System#mapLibraryName(String)} gives. For each library extension, a further name replaces the
     * extension of the first name with the library extension.
     *
     * @param libname the name of the library
     * @param extensions a comma separated list of library extensions, or {@code null}
     * @return the file names
     */
    static List<String> libraryNames(String libname, String extensions) {
        String mapped = System.mapLibraryName(libname);

        List<String> result = new ArrayList<>();
        result.add(mapped);

        if (extensions != null) {
            int dot = mapped.lastIndexOf('.');
            String base = dot < 0 ? mapped : mapped.substring(0, dot);

            for (String entry : extensions.split(",")) {
                String extension = entry.trim();
                if (!extension.isEmpty()) {
                    result.add(base + "." + extension);
                }
            }
        }

        return result;
    }

    public Enumeration<URL> findEntries(
            String path, String filePattern, boolean includeDirectory, boolean recurse) {
        if (path.startsWith("/")) {
            path = path.substring(1);
        }
        if (!path.endsWith("/") && path.length() > 1) {
            path += "/";
        }
        if (filePattern == null) {
            filePattern = "*";
        }

        if (path.length() == 0 && filePattern.length() == 0) {
            return Collections.enumeration(
                    Collections.<URL>singleton(
                            UrlUtils.generateEntryUrl(
                                    getFrameworkName(), getBundleId(), "", getGeneration())));
        }

        Object targets;
        try {
            targets = parseValue(filePattern);
            if (targets == null) {
                return null;
            }
        } catch (InvalidSyntaxException ise) {
            return null;
        }

        List<URL> result = new ArrayList<>();
        Enumeration<? extends ZipEntry> entries = archive.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String entryName = entry.getName();
            if (entryName.startsWith(path)
                    && (entryName.length() != path.length() || filePattern.length() == 0)) {
                int count = 0;
                entryName = entryName.substring(path.length());
                for (int i = 0; i < entryName.length(); i++) {
                    if (entryName.charAt(i) == '/') {
                        count++;
                    }
                }

                if (!entry.isDirectory()) {
                    if (count == 0 && Util.match(targets, entryName)) {
                        result.add(
                                UrlUtils.generateEntryUrl(
                                        getFrameworkName(),
                                        getBundleId(),
                                        entry.getName(),
                                        getGeneration()));
                    } else if (recurse
                            && Util.match(
                                    targets, entryName.substring(entryName.lastIndexOf('/') + 1))) {
                        result.add(
                                UrlUtils.generateEntryUrl(
                                        getFrameworkName(),
                                        getBundleId(),
                                        entry.getName(),
                                        getGeneration()));
                    }
                } else if (includeDirectory) {
                    entryName = entryName.substring(0, Math.max(0, entryName.length() - 1));

                    if (count == 0 && Util.match(targets, entryName)) {
                        result.add(
                                UrlUtils.generateEntryUrl(
                                        getFrameworkName(),
                                        getBundleId(),
                                        entry.getName(),
                                        getGeneration()));
                    } else if ((recurse || count <= 1)
                            && Util.match(
                                    targets, entryName.substring(entryName.lastIndexOf('/') + 1))) {
                        result.add(
                                UrlUtils.generateEntryUrl(
                                        getFrameworkName(),
                                        getBundleId(),
                                        entry.getName(),
                                        getGeneration()));
                    }
                }
            }
        }

        return result.isEmpty() ? null : Collections.enumeration(result);
    }

    public L18nResourceBundle getResourceBundle(Locale locale) {
        String baseName = this.getBundleLocalization();
        if (baseName == null) {
            baseName = "OSGI-INF/l10n/bundle";
        }

        return getResourceBundle(baseName, locale);
    }

    @Override
    @SuppressWarnings({"EmptyCatchBlock"})
    public L18nResourceBundle getResourceBundle(String baseName, Locale locale) {
        String path = baseName + (locale != null ? "_" + locale : "") + ".properties";
        JarEntry entry = findEntry(path);
        if (entry == null) {
            return null;
        }

        try (InputStream in = openEntry(entry)) {
            return new L18nResourceBundle(in);
        } catch (IOException ioe) {
            // The localization resource cannot be read. The method returns null.
            return null;
        }
    }

    public InputStream getInputStreamForCodeSource() throws IOException {
        return new FileInputStream(new File(archiveRoot, ARCHIVE_JAR_NAME));
    }

    public InputStream getInputStreamForEntry(String path) throws IOException {
        ZipEntry zipEntry = findEntry(path);

        if (zipEntry == null) {
            throw new IOException("Path does not exist: " + path);
        } else {
            return openEntry(zipEntry);
        }
    }

    public InputStream getInputStreamForResource(int location, String path) throws IOException {
        if (location < 0 || location >= resourceLocations.size()) {
            throw new IOException("Resource location index is out of bounds");
        }

        ResourceLocation resourceLocation = resourceLocations.get(location);
        ResourceHandle handle = resourceLocation.getResourceHandle(path);

        if (handle == null) {
            throw new IOException("Path does not correspond to a resource");
        }

        return handle.getInputStream();
    }

    public Certificate[] getCertificates() {
        if (certificates == null) {
            List<List<X509Certificate>> chains = getSignerChains();
            List<List<X509Certificate>> trusted =
                    SecurityUtils.getTrustedChains(chains, getFramework().getTrustManager());
            certificates = SecurityUtils.flatten(trusted);
        }

        return certificates == null ? null : certificates.clone();
    }

    @Override
    public List<List<X509Certificate>> getSignerChains() {
        synchronized (signerLock) {
            if (signerChains == null) {
                File archiveFile = new File(archiveRoot, ARCHIVE_JAR_NAME);
                JarDigests digests = new JarDigests();
                PrivilegedAction<List<List<X509Certificate>>> action =
                        () -> SecurityUtils.getSignerChains(archiveFile, digests);
                List<List<X509Certificate>> chains = AccessController.doPrivileged(action);
                archiveDigests = chains.isEmpty() ? null : digests;
                signerChains = Collections.unmodifiableList(chains);
            }

            return signerChains;
        }
    }

    /**
     * Returns the digests of the verified entries of the archive. The first call checks the signers
     * of the archive.
     *
     * @return the digests, or {@code null} if the archive is unsigned
     */
    private JarDigests getArchiveDigests() {
        synchronized (signerLock) {
            List<List<X509Certificate>> chains = getSignerChains();

            return chains.isEmpty() ? null : archiveDigests;
        }
    }

    /**
     * Finds an entry by its name. If no file has the name, the method finds a directory with the
     * name. In a signed archive, it finds a directory only if the name ends with {@code /}, or if
     * the directory contains a verified file.
     *
     * @param path the name of the entry
     * @return the entry, or {@code null} if the archive does not have the entry
     */
    private JarEntry findEntry(String path) {
        JarEntry entry = archive.getJarEntry(path);
        if (entry == null || path.endsWith("/") || !isUnverifiedDirectory(path + "/")) {
            return entry;
        }

        return getArchiveDigests().containsFile(path) ? entry : null;
    }

    @Override
    public boolean isUnverifiedDirectory(String name) {
        if (archive.getJarEntry(name) == null) {
            return false;
        }

        JarDigests digests = getArchiveDigests();

        return digests != null && !digests.containsEntryIn(name);
    }

    /** Tells if the archive is signed and the signer check did not verify a file of it. */
    private boolean isUnverified(ZipEntry entry) {
        JarDigests digests = getArchiveDigests();
        String name = entry.getName();
        boolean result = digests != null && !entry.isDirectory() && !digests.containsFile(name);
        if (result) {
            LOGGER.log(Level.WARNING, "File of a signed bundle is not verified: {0}", name);
        }

        return result;
    }

    private InputStream openEntry(ZipEntry entry) throws IOException {
        JarDigests digests = getArchiveDigests();

        return openEntry(archive, entry, digests);
    }

    /**
     * Opens a stream to an entry of a JAR file. If digests are available, the stream gives the
     * content that this method compared with them.
     *
     * @param jarFile the JAR file
     * @param entry the entry
     * @param digests the digests of the entries of the JAR file, or {@code null}
     * @return a stream of the entry content
     * @throws IOException if the entry cannot be read, or if its content does not match its digest.
     *     An entry without a digest does not match, unless it is an empty directory. If a verified
     *     file has the same name, the directory must contain a verified file.
     */
    private static InputStream openEntry(JarFile jarFile, ZipEntry entry, JarDigests digests)
            throws IOException {
        InputStream stream = jarFile.getInputStream(entry);
        if (digests == null || stream == null) {
            return stream;
        }

        byte[] content;
        try (InputStream in = stream) {
            content = Util.readAll(in);
        }

        String name = entry.getName();
        // On Java 8, a lookup of a directory without the final slash gives an entry without it.
        boolean directory =
                content.length == 0
                        && (digests.canBeDirectory(name)
                                || !digests.containsFile(name)
                                        && jarFile.getEntry(name + "/") != null);
        if (!directory && !digests.matches(name, content)) {
            throw new IOException("Entry of a signed bundle is not verified: " + name);
        }

        return new ByteArrayInputStream(content);
    }

    /**
     * Writes a nested JAR file and opens it. If this method fails, it deletes the file.
     *
     * @param file the file to write
     * @param content the content of the nested JAR file
     * @return the open JAR file
     * @throws IOException if the file cannot be written, or if the content is not a JAR file
     */
    static JarFile writeNestedJar(File file, byte[] content) throws IOException {
        JarFile result = null;
        try {
            Files.write(file.toPath(), content);
            result = new JarFile(file, false);

            return result;
        } finally {
            if (result == null && file.exists() && !file.delete()) {
                LOGGER.log(Level.WARNING, "Unable to delete partial nested jar " + file);
            }
        }
    }

    /**
     * Reads the manifest of a JAR file and compares it with its digest. If the signer check
     * recorded the name of the manifest, only the entry with this name is the manifest.
     *
     * @param jarFile the JAR file
     * @param digests the digests of the entries of the JAR file
     * @return the manifest, or {@code null} if the JAR file has no manifest
     * @throws IOException if the manifest cannot be read, or if it does not match its digest
     */
    private static Manifest readManifest(JarFile jarFile, JarDigests digests) throws IOException {
        JarEntry entry = manifestEntry(jarFile, digests);
        if (entry == null) {
            return null;
        }

        try (InputStream in = openEntry(jarFile, entry, digests)) {
            return new Manifest(in);
        }
    }

    /**
     * Returns the entry of the manifest. If the signer check recorded no name, the standard name
     * has priority over a name that differs only in case. If two entries have the same name, the
     * last one applies, as for the digests.
     */
    private static JarEntry manifestEntry(JarFile jarFile, JarDigests digests) {
        String manifestName = digests.getManifestName();
        JarEntry result = null;

        // On some Java versions, a lookup by name can give a directory entry with a final slash.
        Enumeration<JarEntry> entries = jarFile.entries();
        while (entries.hasMoreElements()) {
            JarEntry entry = entries.nextElement();
            String name = entry.getName();
            boolean found =
                    manifestName == null
                            ? JarFile.MANIFEST_NAME.equalsIgnoreCase(name)
                            : manifestName.equals(name);
            if (found
                    && (result == null
                            || JarFile.MANIFEST_NAME.equals(name)
                            || result.getName().equals(name))) {
                result = entry;
            }
        }

        return result;
    }

    @SuppressWarnings({"EmptyCatchBlock"})
    public void close() {
        try {
            archive.close();
        } catch (IOException ioe) {
            // A failure to close the archive is not reported.
        }
    }

    public String toString() {
        return getFrameworkName() + " " + getBundleId() + " " + archive.getName();
    }

    /** Holds the manifest of one JAR file. This class is safe for concurrent use. */
    private static final class ManifestCache {
        private SoftReference<Manifest> reference = new SoftReference<>(null);
        private boolean missing;

        /**
         * Returns the manifest of the JAR file. If digests are available, the manifest agrees with
         * its digest.
         *
         * @param jarFile the JAR file, the same one for each call
         * @param digests the digests of the entries of the JAR file, or {@code null}
         * @return the manifest, or {@code null} if the JAR file has no manifest
         * @throws IOException if the manifest cannot be read, or if it does not match its digest
         */
        synchronized Manifest get(JarFile jarFile, JarDigests digests) throws IOException {
            if (digests == null) {
                return jarFile.getManifest();
            }
            if (missing) {
                return null;
            }

            Manifest result = reference.get();
            if (result == null) {
                result = readManifest(jarFile, digests);
                missing = result == null;
                reference = new SoftReference<>(result);
            }

            return result;
        }
    }

    private class BundleDirectoryResourceLocation extends AbstractUrlResourceLocation {
        private final String path;
        private final int location;
        private final ManifestCache manifestCache = new ManifestCache();

        BundleDirectoryResourceLocation(String path, int location) {
            super(codeSource);
            this.path = (path.length() == 0 || path.endsWith("/") ? path : path + "/");
            this.location = location;
        }

        public ResourceHandle getResourceHandle(String resourceName) {
            ArchiveFileStore archiveFileStore = ArchiveFileStore.this;

            if (resourceName.length() == 0) {
                return new BundleRootResourceHandle(
                        UrlUtils.generateResourceUrl(
                                archiveFileStore.getFrameworkName(),
                                archiveFileStore.getBundleId(),
                                "/",
                                getGeneration(),
                                location));
            }

            String entryName = path + resourceName;
            ZipEntry entry = findEntry(entryName);
            if (entry != null) {
                return new BundleDirectoryResourceHandle(
                        entry,
                        UrlUtils.generateResourceUrl(
                                archiveFileStore.getFrameworkName(),
                                archiveFileStore.getBundleId(),
                                resourceName,
                                getGeneration(),
                                location));
            } else if (entryName.endsWith("/")) {
                Enumeration<JarEntry> enumeration = archive.entries();
                while (enumeration.hasMoreElements()) {
                    if (enumeration.nextElement().getName().startsWith(entryName)) {
                        return new BundleDirectoryResourceHandle(
                                new ZipEntry(entryName),
                                UrlUtils.generateResourceUrl(
                                        archiveFileStore.getFrameworkName(),
                                        archiveFileStore.getBundleId(),
                                        resourceName,
                                        getGeneration(),
                                        location));
                    }
                }
            }

            return null;
        }

        public Manifest getManifest() throws IOException {
            JarDigests digests = getArchiveDigests();

            return manifestCache.get(archive, digests);
        }

        private class BundleDirectoryResourceHandle extends AbstractResourceHandle {
            private final ZipEntry entry;
            private final URL url;

            BundleDirectoryResourceHandle(ZipEntry entry, URL url) {
                this.entry = entry;
                this.url = url;
            }

            public String getName() {
                return entry.getName();
            }

            public URL getUrl() {
                return url;
            }

            public boolean isDirectory() {
                return entry.isDirectory();
            }

            public URL getCodeSourceUrl() {
                return codeSource;
            }

            public InputStream getInputStream() throws IOException {
                return openEntry(entry);
            }

            public int getContentLength() {
                return (int) entry.getSize();
            }

            @Override
            public Manifest getManifest() throws IOException {
                return BundleDirectoryResourceLocation.this.getManifest();
            }

            @Override
            public Certificate[] getCertificates() {
                return ArchiveFileStore.this.getCertificates();
            }
        }

        private class BundleRootResourceHandle extends AbstractResourceHandle {
            private final URL url;

            BundleRootResourceHandle(URL url) {
                this.url = url;
            }

            public String getName() {
                return "/";
            }

            public URL getUrl() {
                return url;
            }

            public boolean isDirectory() {
                return true;
            }

            public URL getCodeSourceUrl() {
                return codeSource;
            }

            public InputStream getInputStream() throws IOException {
                return new InputStream() {
                    public int read() throws IOException {
                        return -1;
                    }
                };
            }

            public int getContentLength() {
                return 0;
            }

            @Override
            public Manifest getManifest() throws IOException {
                return BundleDirectoryResourceLocation.this.getManifest();
            }

            @Override
            public Certificate[] getCertificates() {
                return ArchiveFileStore.this.getCertificates();
            }
        }
    }

    private class BundleJarResourceLocation extends AbstractUrlResourceLocation {
        private final JarFile jarFile;
        private final JarDigests digests;
        private final String path;
        private final int location;
        private final ManifestCache manifestCache = new ManifestCache();

        BundleJarResourceLocation(JarEntry entry, int location) throws BundleException {
            super(
                    UrlUtils.generateCodeSourceUrl(
                            getFrameworkName(), getBundleId(), entry.getName(), getGeneration()));

            this.path = entry.getName();
            this.location = location;

            try {
                File jarLocation = new File(tmp, Util.strip(entry.getName()));
                requireBelowTmp(jarLocation);

                FileUtils.buildDirectoriesFromFilePath(tmp, entry.getName(), '/');
                if (getArchiveDigests() == null) {
                    this.digests = null;
                    Util.copy(archive.getInputStream(entry), new FileOutputStream(jarLocation));
                    this.jarFile = new JarFile(jarLocation, false);
                } else {
                    byte[] content = Util.readAll(openEntry(entry));
                    this.digests = NestedJarDigests.of(content);
                    this.jarFile = writeNestedJar(jarLocation, content);
                }
            } catch (IOException ioe) {
                throw new BundleException("Unable to save nested jar: " + entry.getName(), ioe);
            }
        }

        public ResourceHandle getResourceHandle(String resourceName) {
            JarEntry entry = jarFile.getJarEntry(resourceName);
            if (entry != null) {
                return new BundleJarResourceHandle(
                        entry,
                        UrlUtils.generateResourceUrl(
                                getFrameworkName(),
                                getBundleId(),
                                "/" + resourceName,
                                getGeneration(),
                                location));
            }
            return null;
        }

        public Manifest getManifest() throws IOException {
            return manifestCache.get(jarFile, digests);
        }

        private class BundleJarResourceHandle extends AbstractResourceHandle {
            private final JarEntry entry;
            private final URL url;

            BundleJarResourceHandle(JarEntry entry, URL url) {
                this.entry = entry;
                this.url = url;
            }

            public String getName() {
                return entry.getName();
            }

            public URL getUrl() {
                return UrlUtils.generateResourceUrl(
                        getFrameworkName(),
                        getBundleId(),
                        "/" + entry.getName(),
                        getGeneration(),
                        location);
            }

            public boolean isDirectory() {
                return entry.isDirectory();
            }

            public URL getCodeSourceUrl() {
                return ArchiveFileStore.this.codeSource;
            }

            public InputStream getInputStream() throws IOException {
                return openEntry(jarFile, entry, digests);
            }

            public int getContentLength() {
                return (int) entry.getSize();
            }

            @Override
            public Manifest getManifest() throws IOException {
                return BundleJarResourceLocation.this.getManifest();
            }

            @Override
            public Certificate[] getCertificates() {
                return ArchiveFileStore.this.getCertificates();
            }
        }
    }

    // todo: what and why are we copying anything here?

    private static Attributes loadAndProvideAttributes(File generationRoot, InputStream inputStream)
            throws BundleException {
        try {
            File archiveFile = new File(generationRoot, ARCHIVE_JAR_NAME);

            if (!archiveFile.exists()) {
                copyArchive(inputStream, new FileOutputStream(archiveFile));
            }

            return readMainAttributes(new FileInputStream(archiveFile));
        } catch (IOException ioe) {
            throw new BundleException("Problems with the bundle archive", ioe);
        }
    }

    /**
     * Copy a bundle archive to a stream and close the output stream.
     *
     * @param inputStream the stream of the bundle archive
     * @param outputStream the stream to copy to
     * @throws IOException if the copy fails, or the output stream cannot be closed
     */
    static void copyArchive(InputStream inputStream, OutputStream outputStream) throws IOException {
        try (OutputStream out = outputStream) {
            Util.copy(inputStream, out);
        }
    }

    /**
     * Read the main attributes of a jar manifest and close the stream.
     *
     * @param archive the stream of the jar
     * @return the main attributes of the jar manifest
     * @throws IOException if the stream cannot be read or closed
     */
    static Attributes readMainAttributes(InputStream archive) throws IOException {
        try (JarInputStream jarInputStream = new JarInputStream(archive)) {
            return jarInputStream.getManifest().getMainAttributes();
        }
    }
}
