// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import org.apache.xbean.classloader.ResourceLocation;
import org.osgi.framework.BundleException;
import org.osgi.framework.Version;
import org.papoose.core.FragmentAttachmentDirective;
import org.papoose.core.L18nResourceBundle;
import org.papoose.core.descriptions.DynamicDescription;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.descriptions.FragmentDescription;
import org.papoose.core.descriptions.ImportDescription;
import org.papoose.core.descriptions.LazyActivationDescription;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.descriptions.RequireDescription;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.SortedSet;
import java.util.jar.Attributes;

/**
 * The stored archive of one generation of a bundle. An archive store supplies the manifest headers,
 * the entries and the class path resources of that generation.
 *
 * <p>A {@link Store} creates and loads archive stores.
 */
public interface ArchiveStore {
    /**
     * Returns the name of the framework that owns this archive store.
     *
     * @return the framework name
     */
    String getFrameworkName();

    /**
     * Returns the identifier of the bundle that owns this archive.
     *
     * @return the bundle identifier
     */
    long getBundleId();

    /**
     * Returns the generation number of this archive. The bundle manager uses this number as the key
     * of the generation in the generation map of the bundle.
     *
     * @return the generation number
     */
    int getGeneration();

    /**
     * Returns the main attributes of the bundle manifest.
     *
     * @return the manifest headers
     */
    Attributes getAttributes();

    /**
     * Returns the value of the {@code Bundle-Activator} manifest header.
     *
     * @return the activator class name, or {@code null} if the manifest has no {@code
     *     Bundle-Activator} header
     */
    String getBundleActivatorClass();

    /**
     * Returns the bundle symbolic name, without its directives.
     *
     * @return the bundle symbolic name
     */
    String getBundleSymbolicName();

    /**
     * Returns whether the bundle is a singleton. The {@code singleton} directive of the {@code
     * Bundle-SymbolicName} header sets this value.
     *
     * @return true if the bundle is a singleton, false otherwise
     */
    boolean isSingleton();

    /**
     * Returns the {@code fragment-attachment} directive of the {@code Bundle-SymbolicName} header.
     *
     * @return the directive value. The default is {@link FragmentAttachmentDirective#ALWAYS}.
     */
    FragmentAttachmentDirective getFragmentAttachmentDirective();

    /**
     * Returns the URL of the {@code Bundle-UpdateLocation} manifest header.
     *
     * @return the update location, or {@code null} if the manifest has no {@code
     *     Bundle-UpdateLocation} header
     */
    URL getBundleUpdateLocation();

    /**
     * Returns the bundle version.
     *
     * @return the bundle version
     */
    Version getBundleVersion();

    /**
     * Returns the targets of the entries of the {@code Bundle-ClassPath} manifest header, in header
     * order. A target has no quotes and no leading {@code /}. The list holds no parameters. The
     * target {@code "."} is the root of the archive.
     *
     * @return the class path targets. The list holds only {@code "."} if the manifest has no {@code
     *     Bundle-ClassPath} header.
     */
    List<String> getBundleClassPath();

    /**
     * Returns the native code descriptions of the {@code Bundle-NativeCode} manifest header.
     *
     * @return the native code descriptions. The list is empty if the manifest has no {@code
     *     Bundle-NativeCode} header.
     */
    List<NativeCodeDescription> getBundleNativeCodeList();

    /**
     * Returns the execution environments of the {@code Bundle-RequiredExecutionEnvironment}
     * manifest header.
     *
     * @return the required execution environments. The list is empty if the manifest has no {@code
     *     Bundle-RequiredExecutionEnvironment} header.
     */
    List<String> getBundleRequiredExecutionEnvironment();

    /**
     * Returns the descriptions of the {@code Export-Package} manifest header.
     *
     * @return the export descriptions
     */
    List<ExportDescription> getExportDescriptions();

    /**
     * Returns the descriptions of the {@code Import-Package} manifest header.
     *
     * @return the import descriptions
     */
    List<ImportDescription> getImportDescriptions();

    /**
     * Returns the descriptions of the {@code Require-Bundle} manifest header.
     *
     * @return the require descriptions
     */
    List<RequireDescription> getRequireDescriptions();

    /**
     * Returns the descriptions of the {@code DynamicImport-Package} manifest header.
     *
     * @return the dynamic import descriptions
     */
    List<DynamicDescription> getDynamicDescriptions();

    /**
     * Returns the description of the {@code Fragment-Host} manifest header.
     *
     * @return the fragment description, or {@code null} if the bundle is not a fragment
     */
    FragmentDescription getFragmentDescription();

    /**
     * Tells if the archive is signed and has a directory that contains no verified file.
     *
     * <p>The default implementation returns {@code false}.
     *
     * @param name the name of the directory, with a slash at the end
     * @return {@code true} if the archive has such a directory
     */
    default boolean isUnverifiedDirectory(String name) {
        return false;
    }

    /**
     * Registers a class path element of this archive and returns its resource location. A second
     * call with the same element returns the same resource location.
     *
     * <p>The archive store gives each registered resource location an index, in order of
     * registration. {@link #getInputStreamForResource} takes this index.
     *
     * @param classPathElement an entry of the bundle class path. The value {@code "."} means the
     *     root of the archive.
     * @return the resource location, or {@code null} if the archive has no entry for the element.
     *     An element that has no directory entry is a directory if the archive has an entry below
     *     it.
     * @throws BundleException if the archive store cannot create the resource location
     */
    ResourceLocation registerClassPathElement(String classPathElement) throws BundleException;

    /**
     * Returns the description of the {@code Bundle-ActivationPolicy} manifest header.
     *
     * @return the lazy activation description
     */
    LazyActivationDescription getLazyActivationDescription();

    /**
     * Returns whether the {@code Bundle-ActivationPolicy} manifest header sets lazy activation.
     *
     * @return true if the bundle uses lazy activation, false otherwise
     */
    boolean isLazyActivationPolicy();

    /**
     * Returns the absolute path of a file that holds a native library of the selected native code
     * clause of this archive. The bundle class loader asks each of its archive stores in turn. It
     * uses the first result that is not {@code null}.
     *
     * @param libname the name of the library
     * @return the absolute path of the file, or {@code null} if the selected clause of this archive
     *     store has no native library for the name
     */
    String loadLibrary(String libname);

    /**
     * Returns the URLs of the archive entries that match a file pattern.
     *
     * @param path the directory in the archive to search
     * @param filePattern the pattern that entry names must match
     * @param includeDirectory true to include directory entries in the result
     * @param recurse true to search the subdirectories of {@code path}
     * @return the URLs of the matching entries, or {@code null} if no entry matches
     */
    Enumeration<URL> findEntries(
            String path, String filePattern, boolean includeDirectory, boolean recurse);

    /**
     * Returns the localization resource bundle of the archive for a locale.
     *
     * @param locale the locale of the resource bundle
     * @return the resource bundle, or {@code null} if the archive has no localization file for the
     *     locale
     */
    L18nResourceBundle getResourceBundle(Locale locale);

    /**
     * Returns the localization resource bundle of the archive for a base name and a locale. The
     * path of the entry is the base name, then an underscore and the locale if the locale is not
     * {@code null}, then {@code .properties}. The framework calls this method for each step of the
     * localization search, so an archive without the entry returns {@code null}.
     *
     * <p>The default implementation reads the entry with {@link #getInputStreamForEntry(String)}.
     * It returns {@code null} if that method throws an {@code IOException} or returns {@code null}.
     *
     * @param baseName the base name of the localization entries
     * @param locale the locale of the resource bundle, or {@code null} for the entry without a
     *     locale
     * @return the resource bundle, or {@code null} if the archive has no localization entry at the
     *     path
     * @throws IllegalArgumentException if the entry has a malformed Unicode escape
     */
    default L18nResourceBundle getResourceBundle(String baseName, Locale locale) {
        String path = baseName + (locale != null ? "_" + locale : "") + ".properties";

        try (InputStream in = getInputStreamForEntry(path)) {
            return in == null ? null : new L18nResourceBundle(in);
        } catch (IOException ioe) {
            // The archive has no readable entry at the path.
            return null;
        }
    }

    /**
     * Opens a stream to the content of the whole bundle archive.
     *
     * @return a stream of the bundle archive
     * @throws IOException if the archive store cannot open the stream
     */
    InputStream getInputStreamForCodeSource() throws IOException;

    /**
     * Opens a stream to an entry of the archive.
     *
     * @param path the path of the entry in the archive
     * @return a stream of the entry content
     * @throws IOException if the archive has no entry at the path, or if the archive store cannot
     *     open the stream
     */
    InputStream getInputStreamForEntry(String path) throws IOException;

    /**
     * Opens a stream to a resource in a registered class path element.
     *
     * @param location the index of the resource location, from {@link #registerClassPathElement}
     * @param path the path of the resource in the resource location
     * @return a stream of the resource content
     * @throws IOException if no resource location has the index, or if the resource location has no
     *     resource at the path
     */
    InputStream getInputStreamForResource(int location, String path) throws IOException;

    /**
     * Returns the certificates of the signers of the archive.
     *
     * @return the signer certificates. The result can be {@code null}.
     */
    Certificate[] getCertificates();

    /**
     * Returns the certificate chains of the signers that sign all resources of the archive with a
     * valid signature. This method does not check the trust of the chains.
     *
     * <p>The default implementation returns an empty list.
     *
     * @return the signer chains, signer certificate first. The list is empty if the archive is
     *     unsigned.
     */
    default List<List<X509Certificate>> getSignerChains() {
        return Collections.emptyList();
    }

    /**
     * Sets the native code clause that {@link #loadLibrary(String)} uses. The framework calls this
     * method when it resolves the bundle.
     *
     * @param nativeCodeDescriptions a set that holds the selected native code clause, or an empty
     *     set if no clause is selected
     * @throws BundleException if a path of the selected clause does not name a library in this
     *     archive
     */
    void assignNativeCodeDescriptions(SortedSet<NativeCodeDescription> nativeCodeDescriptions)
            throws BundleException;

    /** Closes this archive store. */
    void close();
}
