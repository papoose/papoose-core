// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.osgi.framework.Constants;
import org.papoose.core.descriptions.DynamicDescription;
import org.papoose.core.descriptions.FragmentDescription;
import org.papoose.core.descriptions.ImportDescription;
import org.papoose.core.descriptions.RequireDescription;
import org.papoose.core.util.AttributesWrapper;

import java.lang.reflect.Method;
import java.util.List;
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

    private static Attributes headers(String name, String value) {
        Attributes headers = new Attributes();
        headers.putValue(name, value);
        return new AttributesWrapper(headers);
    }
}
