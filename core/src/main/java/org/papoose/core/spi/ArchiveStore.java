// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.security.cert.Certificate;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.SortedSet;
import java.util.jar.Attributes;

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


/**
 *
 */
public interface ArchiveStore extends Comparable<ArchiveStore>
{
    String getFrameworkName();

    long getBundleId();

    int getGeneration();

    Attributes getAttributes();

    String getBundleActivatorClass();

    String getBundleSymbolicName();

    boolean isSingleton();

    URL getBundleUpdateLocation();

    Version getBundleVersion();

    List<String> getBundleClassPath();

    List<NativeCodeDescription> getBundleNativeCodeList();

    List<String> getBundleRequiredExecutionEnvironment();

    List<ExportDescription> getExportDescriptions();

    List<ImportDescription> getImportDescriptions();

    List<RequireDescription> getRequireDescriptions();

    List<DynamicDescription> getDynamicDescriptions();

    FragmentDescription getFragmentDescription();

    ResourceLocation registerClassPathElement(String classPathElement) throws BundleException;

    LazyActivationDescription getLazyActivationDescription();

    boolean isLazyActivationPolicy();

    String loadLibrary(String libname);

    Enumeration<URL> findEntries(String path, String filePattern, boolean includeDirectory, boolean recurse);

    L18nResourceBundle getResourceBundle(Locale locale);

    InputStream getInputStreamForCodeSource() throws IOException;

    InputStream getInputStreamForEntry(String path) throws IOException;

    InputStream getInputStreamForResource(int location, String path) throws IOException;

    Certificate[] getCertificates();

    /**
     * Set the native code descriptions that the bundle store is to use
     * when loading native code libraries.
     *
     * @param nativeCodeDescriptions the sorted set of native code descriptions
     * @throws BundleException if any entry in the set does not have a physical library
     */
    void assignNativeCodeDescriptions(SortedSet<NativeCodeDescription> nativeCodeDescriptions) throws BundleException;

    void close();
}
