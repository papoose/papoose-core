// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

import org.apache.xbean.classloader.ResourceLocation;
import org.junit.Test;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.papoose.core.descriptions.DynamicDescription;
import org.papoose.core.descriptions.FragmentDescription;
import org.papoose.core.descriptions.ImportDescription;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.descriptions.RequireDescription;
import org.papoose.core.util.AttributesWrapper;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.security.cert.Certificate;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.SortedSet;
import java.util.jar.Attributes;

/** Tests the header parse methods of {@link AbstractArchiveStore}. */
public class AbstractArchiveStoreTest {
    private static final String RANGE = "1.0";

    @Test
    public void dynamicImportReadsBundleVersion() throws Exception {
        Attributes headers =
                headers("DynamicImport-Package", "com.acme;bundle-version=\"" + RANGE + "\"");

        List<DynamicDescription> descriptions =
                AbstractArchiveStore.obtainBundleDynamicImportList(headers);

        Object bundleVersion = descriptions.get(0).getParameters().get("bundle-version");
        assertEquals(VersionRange.parseVersionRange(RANGE), bundleVersion);
    }

    @Test
    public void dynamicImportKeepsQuotedComma() throws Exception {
        String range = "[1.0,2.0)";
        Attributes headers =
                headers(
                        "DynamicImport-Package",
                        "com.acme;version=\"" + range + "\",org.acme;version=\"" + range + "\"");

        List<DynamicDescription> descriptions =
                AbstractArchiveStore.obtainBundleDynamicImportList(headers);

        assertEquals(2, descriptions.size());
        Object version = descriptions.get(0).getParameters().get("version");
        assertEquals(VersionRange.parseVersionRange(range), version);
    }

    @Test
    public void importReadsBundleVersion() throws Exception {
        Attributes headers =
                headers(Constants.IMPORT_PACKAGE, "com.acme;bundle-version=\"" + RANGE + "\"");

        List<ImportDescription> descriptions = AbstractArchiveStore.obtainBundleImportList(headers);

        Object bundleVersion = descriptions.get(0).getParameters().get("bundle-version");
        assertEquals(VersionRange.parseVersionRange(RANGE), bundleVersion);
    }

    @Test
    public void requireBundleReadsBundleVersion() throws Exception {
        Attributes headers =
                headers(Constants.REQUIRE_BUNDLE, "com.acme;bundle-version=\"" + RANGE + "\"");

        List<RequireDescription> descriptions =
                AbstractArchiveStore.obtainBundleRequireBundle(headers);

        Object bundleVersion = descriptions.get(0).getParameters().get("bundle-version");
        assertEquals(VersionRange.parseVersionRange(RANGE), bundleVersion);
    }

    @Test
    public void fragmentHostReadsBundleVersion() throws Exception {
        Attributes headers =
                headers(Constants.FRAGMENT_HOST, "com.acme;bundle-version=\"" + RANGE + "\"");
        Method method =
                AbstractArchiveStore.class.getDeclaredMethod(
                        "obtainBundleFragementHost", Attributes.class);
        method.setAccessible(true);

        FragmentDescription description = (FragmentDescription) method.invoke(null, headers);

        assertEquals(VersionRange.parseVersionRange(RANGE), description.getVersionRange());
    }

    @Test
    public void getAttributesReturnsCopy() throws Exception {
        TestArchiveStore store = new TestArchiveStore();

        store.getAttributes().putValue("X-Added", "value");

        assertNull(store.getAttributes().getValue("X-Added"));
    }

    @Test
    public void listGettersReturnUnmodifiableLists() throws Exception {
        TestArchiveStore store = new TestArchiveStore();

        assertUnmodifiable(store.getBundleClassPath());
        assertUnmodifiable(store.getBundleNativeCodeList());
        assertUnmodifiable(store.getBundleRequiredExecutionEnvironment());
        assertUnmodifiable(store.getDynamicDescriptions());
        assertUnmodifiable(store.getExportDescriptions());
        assertUnmodifiable(store.getImportDescriptions());
        assertUnmodifiable(store.getRequireDescriptions());
    }

    private static void assertUnmodifiable(List<?> list) {
        try {
            list.clear();
            fail("The list is modifiable");
        } catch (UnsupportedOperationException expected) {
            // The list is unmodifiable.
        }
    }

    private static Attributes headers(String name, String value) {
        Attributes headers = new Attributes();
        headers.putValue(name, value);
        return new AttributesWrapper(headers);
    }

    private static final class TestArchiveStore extends AbstractArchiveStore {
        TestArchiveStore() throws BundleException {
            super(null, 1, 0, manifest());
        }

        private static Attributes manifest() {
            Attributes headers = new Attributes();
            headers.putValue(Constants.BUNDLE_MANIFESTVERSION, "2");
            headers.putValue(Constants.BUNDLE_SYMBOLICNAME, "com.acme");
            headers.putValue(Constants.BUNDLE_CLASSPATH, ".");
            headers.putValue(Constants.EXPORT_PACKAGE, "com.acme");
            headers.putValue(Constants.IMPORT_PACKAGE, "org.acme");
            return headers;
        }

        @Override
        public ResourceLocation registerClassPathElement(String classPathElement) {
            return null;
        }

        @Override
        public String loadLibrary(String libname) {
            return null;
        }

        @Override
        public Enumeration<URL> findEntries(
                String path, String filePattern, boolean includeDirectory, boolean recurse) {
            return null;
        }

        @Override
        public L18nResourceBundle getResourceBundle(Locale locale) {
            return null;
        }

        @Override
        public InputStream getInputStreamForCodeSource() {
            return null;
        }

        @Override
        public InputStream getInputStreamForEntry(String path) {
            return null;
        }

        @Override
        public InputStream getInputStreamForResource(int location, String path) {
            return null;
        }

        @Override
        public Certificate[] getCertificates() {
            return new Certificate[0];
        }

        @Override
        public void assignNativeCodeDescriptions(
                SortedSet<NativeCodeDescription> nativeCodeDescriptions) {}

        @Override
        public void close() {}
    }
}
