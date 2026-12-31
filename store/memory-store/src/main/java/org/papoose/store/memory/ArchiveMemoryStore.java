// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.memory;

import org.apache.xbean.classloader.AbstractResourceHandle;
import org.apache.xbean.classloader.AbstractUrlResourceLocation;
import org.apache.xbean.classloader.ResourceHandle;
import org.apache.xbean.classloader.ResourceLocation;
import org.osgi.framework.BundleException;
import org.osgi.framework.InvalidSyntaxException;
import org.papoose.core.AbstractArchiveStore;
import org.papoose.core.L18nResourceBundle;
import org.papoose.core.Papoose;
import org.papoose.core.UrlUtils;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.util.JarDigests;
import org.papoose.core.util.SecurityUtils;
import org.papoose.core.util.Util;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.security.AccessController;
import java.security.PrivilegedAction;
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
import java.util.jar.Attributes;
import java.util.jar.JarInputStream;
import java.util.jar.Manifest;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** */
class ArchiveMemoryStore extends AbstractArchiveStore {
    private static final String CLASS_NAME = ArchiveMemoryStore.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final List<ResourceLocation> resourceLocations = new ArrayList<>();
    private final Map<String, ResourceLocation> path2locations = new HashMap<>();
    private static final ThreadLocal<byte[]> threadLocalArchive = new ThreadLocal<>();
    private byte[] archiveBytes;
    private final List<ZipEntry> zipEntries = new ArrayList<>();
    private final Map<ZipEntry, byte[]> jarContents = new HashMap<>();
    private final Manifest manifest;
    private final URL codeSource;
    private final Object signerLock = new Object();
    private transient Certificate[] certificates;
    private transient List<List<X509Certificate>> signerChains;
    private transient JarDigests archiveDigests;

    ArchiveMemoryStore(Papoose framework, long bundleId, int generaton, InputStream inputStream)
            throws BundleException {
        super(framework, bundleId, generaton, loadAndProvideAttributes(inputStream));

        try {
            this.archiveBytes = threadLocalArchive.get();
            threadLocalArchive.set(null);

            assert this.archiveBytes != null;

            JarInputStream jarInputStream =
                    new JarInputStream(new ByteArrayInputStream(archiveBytes));

            this.manifest = jarInputStream.getManifest();

            ZipInputStream zipInputStream =
                    new ZipInputStream(new ByteArrayInputStream(archiveBytes));
            ZipEntry jarEntry;
            while ((jarEntry = zipInputStream.getNextEntry()) != null) {
                zipEntries.add(jarEntry);

                byte[] content = Util.readAll(zipInputStream);
                jarContents.put(jarEntry, content);
            }

            this.codeSource =
                    UrlUtils.generateCodeSourceUrl(
                            getFrameworkName(), getBundleId(), "", getGeneration());

            assert this.codeSource != null;

            for (String element : getBundleClassPath()) {
                registerClassPathElement(element);
            }
        } catch (IOException ioe) {
            throw new BundleException("Unable to load jar file", ioe);
        }
    }

    /**
     * Accepts an empty set. The memory archive store does not support native code libraries.
     *
     * @param nativeCodeDescriptions the selected clause, or an empty set
     * @throws BundleException if the set is not empty
     */
    public void assignNativeCodeDescriptions(
            SortedSet<NativeCodeDescription> nativeCodeDescriptions) throws BundleException {
        if (!nativeCodeDescriptions.isEmpty()) {
            throw new BundleException("Memory based archive store does not support native code");
        }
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
            ZipEntry entry = findEntry(path);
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

        for (ZipEntry zipEntry : zipEntries) {
            if (zipEntry.getName().startsWith(prefix)) {
                JarDigests digests = getArchiveDigests();

                return digests == null || digests.containsEntryIn(prefix);
            }
        }

        return false;
    }

    /**
     * Returns {@code null}. The memory archive store never has a selected native code clause.
     *
     * @param libname the name of the library
     * @return {@code null}
     */
    public String loadLibrary(String libname) {
        return null;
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

        for (ZipEntry zipEntry : zipEntries) {
            String entryName = zipEntry.getName();
            if (entryName.startsWith(path)
                    && (entryName.length() != path.length() || filePattern.length() == 0)) {
                int count = 0;
                entryName = entryName.substring(path.length());
                for (int i = 0; i < entryName.length(); i++) {
                    if (entryName.charAt(i) == '/') {
                        count++;
                    }
                }

                if (!zipEntry.isDirectory()) {
                    if (count == 0 && Util.match(targets, entryName)) {
                        result.add(
                                UrlUtils.generateEntryUrl(
                                        getFrameworkName(),
                                        getBundleId(),
                                        zipEntry.getName(),
                                        getGeneration()));
                    } else if (recurse
                            && Util.match(
                                    targets, entryName.substring(entryName.lastIndexOf('/') + 1))) {
                        result.add(
                                UrlUtils.generateEntryUrl(
                                        getFrameworkName(),
                                        getBundleId(),
                                        zipEntry.getName(),
                                        getGeneration()));
                    }
                } else if (includeDirectory) {
                    entryName = entryName.substring(0, Math.max(0, entryName.length() - 1));

                    if (count == 0 && Util.match(targets, entryName)) {
                        result.add(
                                UrlUtils.generateEntryUrl(
                                        getFrameworkName(),
                                        getBundleId(),
                                        zipEntry.getName(),
                                        getGeneration()));
                    } else if ((recurse || count <= 1)
                            && Util.match(
                                    targets, entryName.substring(entryName.lastIndexOf('/') + 1))) {
                        result.add(
                                UrlUtils.generateEntryUrl(
                                        getFrameworkName(),
                                        getBundleId(),
                                        zipEntry.getName(),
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
        ZipEntry entry = findEntry(path);
        if (entry == null) {
            return null;
        }

        try (InputStream in = getInputStream(entry)) {
            return new L18nResourceBundle(in);
        } catch (IOException ioe) {
            // The localization resource cannot be read. The method returns null.
            return null;
        }
    }

    public InputStream getInputStreamForCodeSource() throws IOException {
        return new ByteArrayInputStream(archiveBytes);
    }

    public InputStream getInputStreamForEntry(String path) throws IOException {
        ZipEntry zipEntry = findEntry(path);

        if (zipEntry == null) {
            throw new IOException("Path does not exist: " + path);
        } else {
            return getInputStream(zipEntry);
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
                JarDigests digests = new JarDigests();
                PrivilegedAction<List<List<X509Certificate>>> action =
                        () -> SecurityUtils.getSignerChains(archiveBytes, digests);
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
    private ZipEntry findEntry(String path) {
        ZipEntry entry = getZipEntry(path);
        if (entry == null || path.endsWith("/") || !isUnverifiedDirectory(path + "/")) {
            return entry;
        }

        return getArchiveDigests().containsFile(path) ? entry : null;
    }

    @Override
    public boolean isUnverifiedDirectory(String name) {
        if (getZipEntry(name) == null) {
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

    public void close() {}

    public String toString() {
        return getFrameworkName() + " " + getBundleId();
    }

    private class BundleDirectoryResourceLocation extends AbstractUrlResourceLocation {
        private final String path;
        private final int location;

        BundleDirectoryResourceLocation(String path, int location) {
            super(codeSource);
            this.path = (path.length() == 0 || path.endsWith("/") ? path : path + "/");
            this.location = location;
        }

        public ResourceHandle getResourceHandle(String resourceName) {
            ArchiveMemoryStore archiveFileStore = ArchiveMemoryStore.this;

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
                for (ZipEntry jarEntry : zipEntries) {
                    if (jarEntry.getName().startsWith(entryName)) {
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
            return manifest;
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
                return ArchiveMemoryStore.this.getInputStream(entry);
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
                return ArchiveMemoryStore.this.getCertificates();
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
                return ArchiveMemoryStore.this.getCertificates();
            }
        }
    }

    private class BundleJarResourceLocation extends AbstractUrlResourceLocation {
        private final ZipEntry jarEntry;
        private final byte[] jar;
        private final int location;

        BundleJarResourceLocation(ZipEntry jarEntry, int location) throws BundleException {
            super(
                    UrlUtils.generateCodeSourceUrl(
                            getFrameworkName(),
                            getBundleId(),
                            jarEntry.getName(),
                            getGeneration()));

            this.jarEntry = jarEntry;
            this.location = location;

            try {
                this.jar = getContent(jarEntry);
            } catch (IOException ioe) {
                throw new BundleException("Unable to read nested jar: " + jarEntry.getName(), ioe);
            }
        }

        public ResourceHandle getResourceHandle(String resourceName) {
            ZipInputStream zipInputStream = new ZipInputStream(new ByteArrayInputStream(jar));
            ZipEntry entry;
            try {
                while ((entry = zipInputStream.getNextEntry()) != null) {
                    if (entry.getName().equals(resourceName)) {
                        return new BundleJarResourceHandle(
                                entry,
                                UrlUtils.generateResourceUrl(
                                        getFrameworkName(),
                                        getBundleId(),
                                        "/" + resourceName,
                                        getGeneration(),
                                        location));
                    }
                }
            } catch (IOException ioe) {
                LOGGER.log(
                        Level.WARNING,
                        "Embedded Jar " + jarEntry.getName() + " is unreadable",
                        ioe);
            }
            return null;
        }

        public Manifest getManifest() throws IOException {
            JarInputStream jarInputStream = new JarInputStream(new ByteArrayInputStream(jar));

            return jarInputStream.getManifest();
        }

        private class BundleJarResourceHandle extends AbstractResourceHandle {
            private final ZipEntry entry;
            private final URL url;

            BundleJarResourceHandle(ZipEntry entry, URL url) {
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
                return ArchiveMemoryStore.this.codeSource;
            }

            public InputStream getInputStream() throws IOException {
                ZipInputStream zipInputStream = new ZipInputStream(new ByteArrayInputStream(jar));
                ZipEntry zipEntry;
                while ((zipEntry = zipInputStream.getNextEntry()) != null) {
                    if (entry.getName().equals(zipEntry.getName())) {
                        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
                        Util.copy(zipInputStream, outputStream);

                        outputStream.close();

                        return new ByteArrayInputStream(outputStream.toByteArray());
                    }
                }

                LOGGER.warning(
                        "Jar entry "
                                + entry.getName()
                                + " in "
                                + jarEntry.getName()
                                + " should have been found");

                assert false;

                return null;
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
                return ArchiveMemoryStore.this.getCertificates();
            }
        }
    }

    /**
     * Finds an entry by its name. If no entry has the name, the method adds a final {@code /} and
     * finds a directory.
     */
    private ZipEntry getZipEntry(String path) {
        ZipEntry directory = null;
        for (ZipEntry zipEntry : zipEntries) {
            String name = zipEntry.getName();

            if (name.equals(path)) {
                return zipEntry;
            }
            if (directory == null && name.equals(path + "/")) {
                directory = zipEntry;
            }
        }

        return directory;
    }

    private InputStream getInputStream(ZipEntry entry) throws IOException {
        byte[] content = getContent(entry);

        return content == null ? null : new ByteArrayInputStream(content);
    }

    /**
     * Returns the content of an entry of the archive.
     *
     * @param entry the entry
     * @return the content, or {@code null} if the archive does not have the entry
     * @throws IOException if the archive is signed, and the signer check did not verify the content
     *     of the entry. An empty directory causes no exception. If a verified file has the same
     *     name, the directory must contain a verified file.
     */
    private byte[] getContent(ZipEntry entry) throws IOException {
        byte[] content = jarContents.get(entry);
        if (content == null) {
            return null;
        }

        String name = entry.getName();
        JarDigests digests = getArchiveDigests();
        if (digests == null) {
            return content;
        }

        boolean directory = content.length == 0 && digests.canBeDirectory(name);
        if (!directory && !digests.matches(name, content)) {
            throw new IOException("Entry of a signed bundle is not verified: " + name);
        }

        return content;
    }

    private static Attributes loadAndProvideAttributes(InputStream inputStream)
            throws BundleException {
        try {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

            Util.copy(inputStream, outputStream);

            outputStream.close();

            threadLocalArchive.set(outputStream.toByteArray());

            JarInputStream jarInputStream =
                    new JarInputStream(new ByteArrayInputStream(threadLocalArchive.get()));

            return jarInputStream.getManifest().getMainAttributes();
        } catch (IOException ioe) {
            throw new BundleException("Problems with the bundle archive", ioe);
        }
    }
}
