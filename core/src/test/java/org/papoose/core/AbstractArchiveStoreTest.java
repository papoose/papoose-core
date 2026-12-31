// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.apache.xbean.classloader.ResourceLocation;
import org.junit.Test;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.Version;
import org.papoose.core.descriptions.DynamicDescription;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.descriptions.FragmentDescription;
import org.papoose.core.descriptions.ImportDescription;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.descriptions.RequireDescription;
import org.papoose.core.util.AttributesWrapper;

import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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
    public void dynamicImportSpecificationVersionGivesVersionRange() throws Exception {
        Attributes headers =
                headers("DynamicImport-Package", "com.acme;specification-version=\"1.0\"");

        List<DynamicDescription> descriptions =
                AbstractArchiveStore.obtainBundleDynamicImportList(headers);

        Map<String, Object> parameters = descriptions.get(0).getParameters();
        VersionRange expected = VersionRange.parseVersionRange("1.0");
        assertEquals(expected, parameters.get("specification-version"));
        assertEquals(expected, parameters.get(Constants.VERSION_ATTRIBUTE));
    }

    @Test(expected = BundleException.class)
    public void dynamicImportWithDifferentVersionAndSpecificationVersionIsRejected()
            throws Exception {
        Attributes headers =
                headers(
                        "DynamicImport-Package",
                        "com.acme;version=\"1.0.0\";specification-version=\"2.0.0\"");

        AbstractArchiveStore.obtainBundleDynamicImportList(headers);
    }

    @Test
    public void bundleClassPathEntryWithSeveralTargetsGivesEachTarget() throws Exception {
        List<String> classPath = bundleClassPath("a.jar;b.jar,.");

        assertEquals(Arrays.asList("a.jar", "b.jar", "."), classPath);
    }

    @Test
    public void bundleClassPathSlashTargetGivesRoot() throws Exception {
        List<String> classPath = bundleClassPath("/,/lib/a.jar");

        assertEquals(Arrays.asList(".", "lib/a.jar"), classPath);
    }

    @Test
    public void bundleClassPathQuotedTargetLosesQuotes() throws Exception {
        List<String> classPath = bundleClassPath("\"lib/a,b.jar\",.");

        assertEquals(Arrays.asList("lib/a,b.jar", "."), classPath);
    }

    @Test
    public void bundleClassPathIgnoresParameters() throws Exception {
        List<String> classPath = bundleClassPath(".;x=1;y:=\"a,b\",lib/a.jar;vendor=acme");

        assertEquals(Arrays.asList(".", "lib/a.jar"), classPath);
    }

    @Test
    public void bundleClassPathIgnoresWhitespaceAroundParameterTerminals() throws Exception {
        List<String> classPath = bundleClassPath("a.jar ; y = 2 ; x := 1 ; z :=3 , b.jar;x :=1");

        assertEquals(Arrays.asList("a.jar", "b.jar"), classPath);
    }

    @Test
    public void bundleClassPathDuplicateDirectiveWithWhitespaceIsRejected() {
        assertHeaderIsRejected(Constants.BUNDLE_CLASSPATH, "a.jar;x:=1;x :=2");
    }

    @Test
    public void bundleClassPathTargetWithEqualsAfterPathIsTarget() throws Exception {
        List<String> classPath = bundleClassPath("lib/a=b.jar;x=1");

        assertEquals(Arrays.asList("lib/a=b.jar"), classPath);
    }

    @Test
    public void bundleClassPathParameterWithEscapedQuoteIsAccepted() throws Exception {
        List<String> classPath = bundleClassPath(".;x=\"a\\\"b\",lib/a.jar;y=\"c\\\\\"");

        assertEquals(Arrays.asList(".", "lib/a.jar"), classPath);
    }

    @Test
    public void bundleClassPathFirstPartWithEqualsIsTarget() throws Exception {
        List<String> classPath = bundleClassPath("a=b.jar,x=1;y=2,.");

        assertEquals(Arrays.asList("a=b.jar", "x=1", "."), classPath);
    }

    @Test
    public void bundleClassPathQuotedTargetKeepsSpaces() throws Exception {
        List<String> classPath = bundleClassPath("\" a.jar\", \"b.jar \"");

        assertEquals(Arrays.asList(" a.jar", "b.jar "), classPath);
    }

    @Test
    public void bundleClassPathTargetWithTrailingSlashIsAccepted() throws Exception {
        List<String> classPath = bundleClassPath("WEB-INF/classes/,\"/lib/\"");

        assertEquals(Arrays.asList("WEB-INF/classes/", "lib/"), classPath);
    }

    @Test
    public void bundleClassPathParameterNameCanOccurInEachKindAndEntry() throws Exception {
        List<String> classPath = bundleClassPath("a.jar;x=1;x:=2,b.jar;x=\"\"");

        assertEquals(Arrays.asList("a.jar", "b.jar"), classPath);
    }

    @Test
    public void bundleClassPathWithSyntaxErrorIsRejected() {
        String[] values = {
            "",
            " ",
            "a.jar,",
            ",a.jar",
            "a.jar;;b.jar",
            "a.jar;x=1;b.jar",
            "\"\"",
            "\"a.jar",
            "a.jar;x=",
            "a\"b\".jar",
            "\"a\"b.jar",
            "lib//a.jar",
            "classes//",
            "//",
            "\"lib//a.jar\"",
            "a.jar;x=\"b\\\"",
            ".;x=\"a\"b",
            ".;x=\"a\"b\"c\"",
            ".;x=a b",
            ".;x:=a/b",
            ".;x=1;x=2",
            ".;x:=1;x:=2"
        };

        for (String value : values) {
            assertHeaderIsRejected(Constants.BUNDLE_CLASSPATH, value);
        }
    }

    @Test
    public void importOfJavaPackageIsRejected() {
        assertHeaderIsRejected(Constants.IMPORT_PACKAGE, "org.acme,java.lang");
    }

    @Test
    public void exportOfJavaPackageIsRejected() {
        assertHeaderIsRejected(Constants.EXPORT_PACKAGE, "java.lang");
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
    public void importSpecificationVersionDeclaresVersion() throws Exception {
        Attributes headers =
                headers(Constants.IMPORT_PACKAGE, "com.acme;specification-version=\"1.0\"");

        List<ImportDescription> descriptions = AbstractArchiveStore.obtainBundleImportList(headers);

        Set<String> declared = descriptions.get(0).getDeclaredAttributes();
        assertTrue(declared.contains(Constants.VERSION_ATTRIBUTE));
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
    public void requireBundleIgnoresWhitespaceAroundClauses() throws Exception {
        Attributes headers =
                headers(Constants.REQUIRE_BUNDLE, "com.acme.a , com.acme.b;visibility:=reexport");

        List<RequireDescription> descriptions =
                AbstractArchiveStore.obtainBundleRequireBundle(headers);

        assertEquals("com.acme.a", descriptions.get(0).getSymbolName());
        assertEquals("com.acme.b", descriptions.get(1).getSymbolName());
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
    public void fragmentHostIgnoresWhitespaceAroundSymbolicName() throws Exception {
        Attributes headers = headers(Constants.FRAGMENT_HOST, "host ; bundle-version=1.0");

        FragmentDescription description = obtainFragmentHost(headers);

        assertEquals("host", description.getSymbolName());
    }

    @Test(expected = BundleException.class)
    public void fragmentHostWithTextAfterSymbolicNameIsRejected() throws Throwable {
        Attributes headers = headers(Constants.FRAGMENT_HOST, "host other");

        try {
            obtainFragmentHost(headers);
        } catch (InvocationTargetException ite) {
            throw ite.getCause();
        }
    }

    private static FragmentDescription obtainFragmentHost(Attributes headers) throws Exception {
        Method method =
                AbstractArchiveStore.class.getDeclaredMethod(
                        "obtainBundleFragementHost", Attributes.class);
        method.setAccessible(true);

        return (FragmentDescription) method.invoke(null, headers);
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

    @Test
    public void manifestWithoutManifestVersionAndSymbolicNameIsAccepted() throws Exception {
        TestArchiveStore store = new TestArchiveStore(legacyManifest());

        assertNull(store.getBundleSymbolicName());
        assertEquals(Version.emptyVersion, store.getBundleVersion());
    }

    @Test
    public void legacyManifestWithInvalidVersionAndUpdateLocationIsAccepted() throws Exception {
        Attributes manifest = legacyManifest();
        manifest.putValue(Constants.BUNDLE_VERSION, "Improper value");
        manifest.putValue(Constants.BUNDLE_UPDATELOCATION, "www.example.org");

        TestArchiveStore store = new TestArchiveStore(manifest);

        assertEquals(Version.emptyVersion, store.getBundleVersion());
        assertNull(store.getBundleUpdateLocation());
    }

    @Test(expected = BundleException.class)
    public void symbolicNameWithIllegalCharacterIsRejected() throws Exception {
        new TestArchiveStore(manifest("a b"));
    }

    @Test(expected = BundleException.class)
    public void symbolicNameParameterWithoutValueIsRejected() throws Exception {
        new TestArchiveStore(manifest("a.b;singleton"));
    }

    @Test(expected = BundleException.class)
    public void symbolicNameParameterNameWithWhiteSpaceIsRejected() throws Exception {
        new TestArchiveStore(manifest("a.b;x y=z"));
    }

    @Test(expected = BundleException.class)
    public void symbolicNameUnquotedParameterValueWithWhiteSpaceIsRejected() throws Exception {
        new TestArchiveStore(manifest("a.b;x=a b"));
    }

    @Test
    public void symbolicNameQuotedParameterValueWithWhiteSpaceIsAccepted() throws Exception {
        TestArchiveStore store = new TestArchiveStore(manifest("a.b;x=\"a b\""));

        assertEquals("a.b", store.getBundleSymbolicName());
    }

    @Test
    public void symbolicNameWithSurroundingWhiteSpaceIsTrimmed() throws Exception {
        TestArchiveStore store = new TestArchiveStore(manifest("  a.b ; singleton:=true"));

        assertEquals("a.b", store.getBundleSymbolicName());
    }

    @Test
    public void symbolicNameReadsSingletonDirective() throws Exception {
        TestArchiveStore store = new TestArchiveStore(manifest("a.b;singleton:=true"));

        assertTrue(store.isSingleton());
    }

    @Test(expected = BundleException.class)
    public void symbolicNameWithUnknownSingletonValueIsRejected() throws Exception {
        new TestArchiveStore(manifest("a.b;singleton:=yes"));
    }

    @Test
    public void symbolicNameReadsQuotedFragmentAttachmentNever() throws Exception {
        TestArchiveStore store =
                new TestArchiveStore(manifest("a.b;fragment-attachment:=\"never\""));

        assertEquals(FragmentAttachmentDirective.NEVER, store.getFragmentAttachmentDirective());
    }

    @Test
    public void symbolicNameReadsFragmentAttachmentResolveTime() throws Exception {
        TestArchiveStore store =
                new TestArchiveStore(manifest("a.b;fragment-attachment:=\"resolve-time\""));

        assertEquals(
                FragmentAttachmentDirective.RESOLVE_TIME, store.getFragmentAttachmentDirective());
    }

    @Test(expected = BundleException.class)
    public void symbolicNameWithDuplicateDirectiveIsRejected() throws Exception {
        new TestArchiveStore(
                manifest("a.b;fragment-attachment:=\"always\";fragment-attachment:=\"never\""));
    }

    @Test
    public void legacyManifestMapsExportAndImportHeaders() throws Exception {
        Attributes manifest = legacyManifest();
        manifest.putValue(Constants.EXPORT_PACKAGE, "p;specification-version=1.2");
        manifest.putValue(Constants.IMPORT_PACKAGE, "q;specification-version=1.0");

        TestArchiveStore store = new TestArchiveStore(manifest);

        ExportDescription export = store.getExportDescriptions().get(0);
        assertEquals(new Version(1, 2, 0), export.getParameters().get(Constants.VERSION_ATTRIBUTE));
        assertEquals(new HashSet<>(Arrays.asList("p", "q")), export.getUses());
        Map<String, Object> imports = importVersions(store);
        assertEquals(2, imports.size());
        assertEquals(VersionRange.parseVersionRange("1.0"), imports.get("q"));
        assertEquals(VersionRange.parseVersionRange("1.2"), imports.get("p"));
    }

    @Test
    public void legacyImportSpecificationVersionBecomesVersion() throws Exception {
        Attributes manifest = legacyManifest();
        manifest.putValue(Constants.IMPORT_PACKAGE, "q;specification-version=1.0");

        TestArchiveStore store = new TestArchiveStore(manifest);

        assertEquals(VersionRange.parseVersionRange("1.0"), importVersions(store).get("q"));
    }

    @Test
    public void legacyExportSpecificationVersionBecomesVersion() throws Exception {
        Attributes manifest = legacyManifest();
        manifest.putValue(Constants.EXPORT_PACKAGE, "p;specification-version=1.2");

        TestArchiveStore store = new TestArchiveStore(manifest);

        ExportDescription export = store.getExportDescriptions().get(0);
        assertEquals(new Version(1, 2, 0), export.getParameters().get(Constants.VERSION_ATTRIBUTE));
    }

    @Test
    public void legacyExportGetsUsesDirective() throws Exception {
        Attributes legacy = legacyManifest();
        legacy.putValue(Constants.EXPORT_PACKAGE, "p");
        Attributes current = manifest("a.b");
        current.putValue(Constants.EXPORT_PACKAGE, "p");

        TestArchiveStore legacyStore = new TestArchiveStore(legacy);
        TestArchiveStore currentStore = new TestArchiveStore(current);

        assertFalse(legacyStore.getExportDescriptions().get(0).getUses().isEmpty());
        assertTrue(currentStore.getExportDescriptions().get(0).getUses().isEmpty());
    }

    @Test
    public void legacyExportUsesListsAllImportedAndExportedPackages() throws Exception {
        Attributes manifest = legacyManifest();
        manifest.putValue(Constants.EXPORT_PACKAGE, "p, q");
        manifest.putValue(Constants.IMPORT_PACKAGE, "r");

        TestArchiveStore store = new TestArchiveStore(manifest);

        Set<String> expected = new HashSet<>(Arrays.asList("p", "q", "r"));
        for (ExportDescription export : store.getExportDescriptions()) {
            assertEquals(expected, export.getUses());
        }
    }

    @Test
    public void legacyExportWithoutImportAddsImportWithExportVersion() throws Exception {
        Attributes manifest = legacyManifest();
        manifest.putValue(Constants.EXPORT_PACKAGE, "p;specification-version=1.2");

        TestArchiveStore store = new TestArchiveStore(manifest);

        assertEquals(VersionRange.parseVersionRange("1.2"), importVersions(store).get("p"));
    }

    @Test
    public void legacyExportWithImportDefinitionAddsNoImport() throws Exception {
        Attributes manifest = legacyManifest();
        manifest.putValue(Constants.EXPORT_PACKAGE, "p");
        manifest.putValue(Constants.IMPORT_PACKAGE, "p;specification-version=2.0");

        TestArchiveStore store = new TestArchiveStore(manifest);

        assertEquals(1, store.getImportDescriptions().size());
        assertEquals(VersionRange.parseVersionRange("2.0"), importVersions(store).get("p"));
    }

    @Test(expected = BundleException.class)
    public void legacyManifestWithExportDirectiveIsRejected() throws Exception {
        Attributes manifest = legacyManifest();
        manifest.putValue(Constants.BUNDLE_SYMBOLICNAME, "a.b");
        manifest.putValue(Constants.EXPORT_PACKAGE, "p;uses:=\"q\"");

        new TestArchiveStore(manifest);
    }

    @Test(expected = BundleException.class)
    public void legacyManifestWithImportDirectiveIsRejected() throws Exception {
        Attributes manifest = legacyManifest();
        manifest.putValue(Constants.BUNDLE_SYMBOLICNAME, "a.b");
        manifest.putValue(Constants.IMPORT_PACKAGE, "p;resolution:=optional");

        new TestArchiveStore(manifest);
    }

    @Test(expected = BundleException.class)
    public void legacyManifestWithSymbolicNameDirectiveIsRejected() throws Exception {
        Attributes manifest = legacyManifest();
        manifest.putValue(Constants.BUNDLE_SYMBOLICNAME, "a.b;singleton:=true");

        new TestArchiveStore(manifest);
    }

    @Test(expected = BundleException.class)
    public void legacyManifestWithDynamicImportDirectiveIsRejected() throws Exception {
        Attributes manifest = legacyManifest();
        manifest.putValue(Constants.BUNDLE_SYMBOLICNAME, "a.b");
        manifest.putValue(Constants.DYNAMICIMPORT_PACKAGE, "p;x:=y");

        new TestArchiveStore(manifest);
    }

    @Test
    public void legacyManifestWithSymbolicNameAttributeIsAccepted() throws Exception {
        Attributes manifest = legacyManifest();
        manifest.putValue(Constants.BUNDLE_SYMBOLICNAME, "a.b;x=y");
        manifest.putValue(Constants.DYNAMICIMPORT_PACKAGE, "p;x=y");

        TestArchiveStore store = new TestArchiveStore(manifest);

        assertEquals("a.b", store.getBundleSymbolicName());
    }

    @Test
    public void legacyManifestIgnoresRelease4Headers() throws Exception {
        Attributes manifest = legacyManifest();
        manifest.putValue(Constants.FRAGMENT_HOST, "com.acme.host");
        manifest.putValue(Constants.REQUIRE_BUNDLE, "com.acme.required");
        manifest.putValue(Constants.BUNDLE_ACTIVATIONPOLICY, "lazy");

        TestArchiveStore store = new TestArchiveStore(manifest);

        assertNull(store.getFragmentDescription());
        assertTrue(store.getRequireDescriptions().isEmpty());
        assertFalse(store.isLazyActivationPolicy());
    }

    @Test
    public void activationPolicyWithDirectiveIsLazy() throws Exception {
        Attributes manifest = manifest("a.b");
        manifest.putValue(Constants.BUNDLE_ACTIVATIONPOLICY, "lazy; exclude:=\"a.b.c, a.b.d\"");

        TestArchiveStore store = new TestArchiveStore(manifest);

        assertTrue(store.isLazyActivationPolicy());
        Set<String> expected = new HashSet<>(Arrays.asList("a.b.c", "a.b.d"));
        assertEquals(expected, store.getLazyActivationDescription().getExclude());
    }

    @Test
    public void activationPolicyIgnoresWhiteSpaceAroundPolicy() throws Exception {
        Attributes manifest = manifest("a.b");
        manifest.putValue(Constants.BUNDLE_ACTIVATIONPOLICY, " lazy ");

        TestArchiveStore store = new TestArchiveStore(manifest);

        assertTrue(store.isLazyActivationPolicy());
    }

    @Test(expected = BundleException.class)
    public void unknownActivationPolicyWithDirectiveIsRejected() throws Exception {
        Attributes manifest = manifest("a.b");
        manifest.putValue(Constants.BUNDLE_ACTIVATIONPOLICY, "eager;x:=y");

        new TestArchiveStore(manifest);
    }

    @Test(expected = BundleException.class)
    public void activationPolicyWithMalformedDirectiveIsRejected() throws Exception {
        Attributes manifest = manifest("a.b");
        manifest.putValue(Constants.BUNDLE_ACTIVATIONPOLICY, "lazy; foo");

        new TestArchiveStore(manifest);
    }

    @Test(expected = BundleException.class)
    public void activationPolicyWithMalformedLastDirectiveIsRejected() throws Exception {
        Attributes manifest = manifest("a.b");
        manifest.putValue(Constants.BUNDLE_ACTIVATIONPOLICY, "lazy; exclude:=\"a.b.c\"; foo");

        new TestArchiveStore(manifest);
    }

    @Test(expected = BundleException.class)
    public void activationPolicyWithoutDirectiveAfterSemicolonIsRejected() throws Exception {
        Attributes manifest = manifest("a.b");
        manifest.putValue(Constants.BUNDLE_ACTIVATIONPOLICY, "lazy;");

        new TestArchiveStore(manifest);
    }

    @Test
    public void activationPolicyWithEmptyValueIsRejected() {
        assertEmptyValueIsRejected(Constants.BUNDLE_ACTIVATIONPOLICY, "lazy", ":=");
    }

    @Test
    public void exportPackageWithEmptyValueIsRejected() {
        assertEmptyValueIsRejected(Constants.EXPORT_PACKAGE, "a.b", "=");
        assertEmptyValueIsRejected(Constants.EXPORT_PACKAGE, "a.b", ":=");
        assertHeaderIsRejected(Constants.EXPORT_PACKAGE, "a.b;version=;x=y");
        assertHeaderIsRejected(Constants.EXPORT_PACKAGE, "a.b;x=,c.d");
    }

    @Test
    public void importPackageWithEmptyValueIsRejected() {
        assertEmptyValueIsRejected(Constants.IMPORT_PACKAGE, "a.b", "=");
        assertEmptyValueIsRejected(Constants.IMPORT_PACKAGE, "a.b", ":=");
    }

    @Test
    public void dynamicImportPackageWithEmptyValueIsRejected() {
        assertEmptyValueIsRejected(Constants.DYNAMICIMPORT_PACKAGE, "a.b", "=");
        assertEmptyValueIsRejected(Constants.DYNAMICIMPORT_PACKAGE, "a.b", ":=");
    }

    @Test
    public void requireBundleWithEmptyValueIsRejected() {
        assertEmptyValueIsRejected(Constants.REQUIRE_BUNDLE, "a.b", "=");
        assertEmptyValueIsRejected(Constants.REQUIRE_BUNDLE, "a.b", ":=");
    }

    @Test
    public void requireBundleWithInvalidSymbolicNameIsRejected() {
        assertHeaderIsRejected(Constants.REQUIRE_BUNDLE, "com.acme/x");
        assertHeaderIsRejected(Constants.REQUIRE_BUNDLE, "a..b");
        assertHeaderIsRejected(Constants.REQUIRE_BUNDLE, "a.b,,c.d");
    }

    @Test
    public void requireBundleWithBareParameterIsRejected() {
        assertHeaderIsRejected(Constants.REQUIRE_BUNDLE, "a.b;bad");
        assertHeaderIsRejected(Constants.REQUIRE_BUNDLE, "a.b;");
        assertHeaderIsRejected(Constants.REQUIRE_BUNDLE, "a.b;x=1;");
    }

    @Test
    public void requireBundleWithDuplicateSymbolicNameIsRejected() {
        assertHeaderIsRejected(Constants.REQUIRE_BUNDLE, "a.b,a.b");
        assertHeaderIsRejected(
                Constants.REQUIRE_BUNDLE, "a.b;bundle-version=\"[1,2)\", a.b;visibility:=reexport");
    }

    @Test
    public void fragmentHostWithEmptyValueIsRejected() {
        assertEmptyValueIsRejected(Constants.FRAGMENT_HOST, "a.b", "=");
        assertEmptyValueIsRejected(Constants.FRAGMENT_HOST, "a.b", ":=");
    }

    @Test
    public void emptyQuotedValueIsAccepted() throws Exception {
        Attributes manifest = manifest("a.b");
        manifest.putValue(Constants.BUNDLE_ACTIVATIONPOLICY, "lazy;x:=\"\"");
        manifest.putValue(Constants.EXPORT_PACKAGE, "a.b;x=\"\";y:=\"\"");

        TestArchiveStore store = new TestArchiveStore(manifest);

        assertTrue(store.isLazyActivationPolicy());
        Map<String, Object> parameters = store.getExportDescriptions().get(0).getParameters();
        assertEquals("", parameters.get("x"));
    }

    @Test
    public void legacyManifestIgnoresEmptyValueInRelease4Headers() throws Exception {
        Attributes manifest = legacyManifest();
        manifest.putValue(Constants.FRAGMENT_HOST, "com.acme.host;x=;y=z");
        manifest.putValue(Constants.REQUIRE_BUNDLE, "com.acme.required;x=;y=z");
        manifest.putValue(Constants.BUNDLE_ACTIVATIONPOLICY, "lazy;x:=;y:=z");

        TestArchiveStore store = new TestArchiveStore(manifest);

        assertNull(store.getFragmentDescription());
        assertTrue(store.getRequireDescriptions().isEmpty());
        assertFalse(store.isLazyActivationPolicy());
    }

    @Test
    public void legacyManifestIgnoresInvalidRelease4Headers() throws Exception {
        Attributes manifest = legacyManifest();
        manifest.putValue(Constants.FRAGMENT_HOST, "com.acme.host;bad");
        manifest.putValue(Constants.REQUIRE_BUNDLE, "com.acme.required;bad");
        manifest.putValue(Constants.BUNDLE_ACTIVATIONPOLICY, "eager");

        TestArchiveStore store = new TestArchiveStore(manifest);

        assertNull(store.getFragmentDescription());
    }

    @Test
    public void nativeCodeAcceptsPathWithDirectory() throws Exception {
        List<NativeCodeDescription> descriptions =
                nativeCode("lib/linux/libhttp.so; osname=Linux; processor=mips");

        assertEquals(1, descriptions.size());
        assertEquals(
                Arrays.asList("lib/linux/libhttp.so"),
                new ArrayList<>(descriptions.get(0).getPaths()));
    }

    @Test
    public void nativeCodeKeepsPathOrder() throws Exception {
        List<NativeCodeDescription> descriptions =
                nativeCode(
                        "lib1/http.dll; lib2/http.dll; lib3/foo.dll; osname=Win32; processor=x86");

        assertEquals(
                Arrays.asList("lib1/http.dll", "lib2/http.dll", "lib3/foo.dll"),
                new ArrayList<>(descriptions.get(0).getPaths()));
    }

    @Test
    public void nativeCodeReadsSpecExampleWithWhiteSpace() throws Exception {
        List<NativeCodeDescription> descriptions =
                nativeCode(
                        "/lib/http.DLL ; /lib/zlib.dll ; osname = Windows95 ; osname = Windows98 ;"
                            + " osname = WindowsNT ; processor = x86 ; selection-filter="
                            + " \"(org.osgi.framework.windowing.system=win32)\" ; language = en ;"
                            + " language = se , lib/solaris/libhttp.so ; osname = Solaris ; osname"
                            + " = SunOS ; processor = sparc, lib/linux/libhttp.so ; osname = Linux"
                            + " ; processor = mips ; selection-filter ="
                            + " \"(org.osgi.framework.windowing.system=gtk)\"");

        assertEquals(3, descriptions.size());
        assertEquals(0, descriptions.get(0).getOrdinal());
        assertEquals(1, descriptions.get(1).getOrdinal());
        assertEquals(2, descriptions.get(2).getOrdinal());
        assertEquals(
                Arrays.asList("/lib/http.DLL", "/lib/zlib.dll"),
                new ArrayList<>(descriptions.get(0).getPaths()));
        assertEquals(
                Arrays.asList("Windows95", "Windows98", "WindowsNT"),
                descriptions.get(0).getOsNames());
        assertEquals(Arrays.asList("en", "se"), descriptions.get(0).getLanguages());
    }

    @Test
    public void nativeCodeOptionalClauseIsWildcard() throws Exception {
        List<NativeCodeDescription> descriptions =
                nativeCode("a.so; osname=Linux; processor=x86, *");

        assertEquals(2, descriptions.size());
        assertSame(NativeCodeDescription.WILDCARD, descriptions.get(1));
    }

    @Test(expected = BundleException.class)
    public void nativeCodeOptionalClauseBeforeLastClauseIsRejected() throws Exception {
        nativeCode("*, a.so; osname=Linux; processor=x86");
    }

    @Test(expected = BundleException.class)
    public void nativeCodeClauseWithoutParameterIsRejected() throws Exception {
        nativeCode("a.so");
    }

    @Test(expected = BundleException.class)
    public void nativeCodeClauseWithoutPathIsRejected() throws Exception {
        nativeCode("osname=Linux; processor=x86");
    }

    @Test(expected = BundleException.class)
    public void nativeCodePathAfterParameterIsRejected() throws Exception {
        nativeCode("a.so; osname=Linux; b.so");
    }

    @Test
    public void nativeCodeKeepsUnquotedValueWithWhiteSpace() throws Exception {
        List<NativeCodeDescription> descriptions =
                nativeCode(
                        "windows_arm/Native.dll; osname=\"windows ce\"; processor=arm_le;"
                                + " language=zz macosx_x86/libNative.jnilib;"
                                + " osname=\"mac os x\"; processor=x86; language=zz");

        assertEquals(1, descriptions.size());
        assertEquals(
                Arrays.asList("zz macosx_x86/libNative.jnilib", "zz"),
                descriptions.get(0).getLanguages());
    }

    @Test
    public void nativeCodeReadsQuotedOsNameWithSpace() throws Exception {
        List<NativeCodeDescription> descriptions =
                nativeCode("a.so; osname=\"mac os x\"; processor=x86");

        assertEquals(Arrays.asList("mac os x"), descriptions.get(0).getOsNames());
    }

    @Test
    public void nativeCodeReadsOsVersionAsVersionRange() throws Exception {
        List<NativeCodeDescription> descriptions =
                nativeCode(
                        "a.so; osname=Linux; processor=x86; osversion=\"[1.0,2.0)\","
                                + " b.so; osname=Linux; processor=x86; osversion=10000.1.3.10-b_c");

        assertEquals(
                Arrays.asList(VersionRange.parseVersionRange("[1.0,2.0)")),
                descriptions.get(0).getOsVersionRanges());
        assertEquals(
                Arrays.asList(VersionRange.parseVersionRange("10000.1.3.10-b_c")),
                descriptions.get(1).getOsVersionRanges());
    }

    @Test(expected = BundleException.class)
    public void nativeCodeWithInvalidOsVersionIsRejected() throws Exception {
        nativeCode("a.so; osname=Linux; processor=x86; osversion=abc");
    }

    @Test
    public void nativeCodeReadsLanguagesAsStrings() throws Exception {
        List<NativeCodeDescription> descriptions =
                nativeCode("a.so; osname=Linux; processor=x86; language=en; language=se");

        assertEquals(Arrays.asList("en", "se"), descriptions.get(0).getLanguages());
        assertEquals("en", descriptions.get(0).getLanguage());
    }

    @Test
    public void nativeCodeKeepsSelectionFilterAsString() throws Exception {
        List<NativeCodeDescription> descriptions =
                nativeCode(
                        "a.so; osname=Linux; processor=x86;"
                                + " selection-filter=\"(com.acme.windowing=gtk)\"");

        assertEquals(
                Arrays.asList("(com.acme.windowing=gtk)"),
                descriptions.get(0).getSelectionFilters());
    }

    @Test
    public void nativeCodeKeepsAllValuesOfDuplicateParameter() throws Exception {
        List<NativeCodeDescription> descriptions =
                nativeCode(
                        "a.dll; osname=Windows95; osname=Windows98; osname=WindowsNT;"
                                + " processor=x86");

        assertEquals(
                Arrays.asList("Windows95", "Windows98", "WindowsNT"),
                descriptions.get(0).getOsNames());
        assertEquals(Arrays.asList("x86"), descriptions.get(0).getProcessors());
    }

    @Test
    public void nativeCodeWithInvalidSelectionFilterIsParsed() throws Exception {
        List<NativeCodeDescription> descriptions =
                nativeCode("a.so; osname=Linux; processor=x86; selection-filter=\"(invalid\"");

        assertEquals(Arrays.asList("(invalid"), descriptions.get(0).getSelectionFilters());
    }

    private static List<NativeCodeDescription> nativeCode(String value) throws BundleException {
        Attributes headers = headers(Constants.BUNDLE_NATIVECODE, value);

        return AbstractArchiveStore.obtainBundleNativeCodeList(headers);
    }

    private static List<String> bundleClassPath(String value) throws BundleException {
        Attributes headers = headers(Constants.BUNDLE_CLASSPATH, value);

        return AbstractArchiveStore.obtainBundleClasspath(headers);
    }

    private static Map<String, Object> importVersions(TestArchiveStore store) {
        Map<String, Object> result = new HashMap<>();
        for (ImportDescription description : store.getImportDescriptions()) {
            for (String packageName : description.getPackageNames()) {
                Object version = description.getParameters().get(Constants.VERSION_ATTRIBUTE);
                assertNull(packageName, result.put(packageName, version));
            }
        }
        return result;
    }

    private static Attributes legacyManifest() {
        Attributes headers = new Attributes();
        headers.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        return headers;
    }

    private static Attributes manifest(String symbolicName) {
        Attributes headers = new Attributes();
        headers.putValue(Constants.BUNDLE_MANIFESTVERSION, "2");
        headers.putValue(Constants.BUNDLE_SYMBOLICNAME, symbolicName);
        return headers;
    }

    private static void assertUnmodifiable(List<?> list) {
        try {
            list.clear();
            fail("The list is modifiable");
        } catch (UnsupportedOperationException expected) {
            // The list is unmodifiable.
        }
    }

    /**
     * Asserts that an empty value makes the install fail. The test puts the empty value in the
     * first, middle, and last positions of the header.
     */
    private static void assertEmptyValueIsRejected(String header, String path, String separator) {
        String empty = "x" + separator;
        String first = "y" + separator + "z";
        String second = "v" + separator + "w";

        assertHeaderIsRejected(header, path + ";" + empty + ";" + first);
        assertHeaderIsRejected(header, path + "; " + empty + " ; " + first);
        assertHeaderIsRejected(header, path + ";" + first + ";" + empty + ";" + second);
        assertHeaderIsRejected(header, path + ";" + first + ";" + empty);
        assertHeaderIsRejected(header, path + ";" + empty + " ");
    }

    private static void assertHeaderIsRejected(String header, String value) {
        Attributes manifest = manifest("a.b");
        manifest.putValue(header, value);

        try {
            new TestArchiveStore(manifest);
        } catch (BundleException expected) {
            return;
        }
        fail("Accepted " + header + ": " + value);
    }

    private static Attributes headers(String name, String value) {
        Attributes headers = new Attributes();
        headers.putValue(name, value);
        return new AttributesWrapper(headers);
    }

    private static final class TestArchiveStore extends AbstractArchiveStore {
        TestArchiveStore() throws BundleException {
            this(defaultManifest());
        }

        TestArchiveStore(Attributes manifest) throws BundleException {
            super(null, 1, 0, manifest);
        }

        private static Attributes defaultManifest() {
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
