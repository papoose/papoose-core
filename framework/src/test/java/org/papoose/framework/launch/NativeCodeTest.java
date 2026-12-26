// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;
import org.papoose.core.BundleClassLoader;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/** Tests the Bundle-NativeCode header: the resolve of a bundle and the native library lookup. */
public class NativeCodeTest {
    private static final String LIBRARY = System.mapLibraryName("acme");
    private static final String PATH = "lib/" + LIBRARY;
    private static final String MATCHING = "; osname=Linux; processor=x86-64";
    private static final String UNMATCHED = "lib/a.so; osname=QNX; processor=x86";

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Framework framework;
    private BundleContext context;

    @Before
    public void setUp() throws Exception {
        Map<String, String> properties = new HashMap<>();
        properties.put(Constants.FRAMEWORK_OS_NAME, "Linux");
        properties.put(Constants.FRAMEWORK_PROCESSOR, "x86-64");
        properties.put(Constants.FRAMEWORK_OS_VERSION, "2.6.0");
        properties.put(Constants.FRAMEWORK_LANGUAGE, "en");

        framework = TestBundles.newFramework(storage.getRoot(), properties);
        framework.init();
        framework.start();
        context = framework.getBundleContext();
    }

    @After
    public void tearDown() throws Exception {
        TestBundles.stopAndWait(framework);
    }

    @Test(timeout = 60000)
    public void installSucceedsWhenNoClauseMatches() throws Exception {
        Bundle bundle = install("unmatched", UNMATCHED, Collections.<String, String>emptyMap());

        assertEquals(Bundle.INSTALLED, bundle.getState());
    }

    @Test(timeout = 60000)
    public void startFailsAndBundleStaysInstalledWhenNoClauseMatches() throws Exception {
        Bundle bundle = install("unmatched", UNMATCHED, Collections.<String, String>emptyMap());

        assertStartFails(bundle);
    }

    @Test(timeout = 60000)
    public void installSucceedsWhenSelectedLibraryIsMissing() throws Exception {
        Bundle bundle = install("missing", PATH + MATCHING, Collections.<String, String>emptyMap());

        assertEquals(Bundle.INSTALLED, bundle.getState());
    }

    @Test(timeout = 60000)
    public void importerIsNotWiredToExporterWithUnsatisfiedNativeCode() throws Exception {
        Manifest exporterManifest = manifest("exporter");
        exporterManifest.getMainAttributes().putValue(Constants.EXPORT_PACKAGE, "com.acme.native");
        exporterManifest.getMainAttributes().putValue(Constants.BUNDLE_NATIVECODE, UNMATCHED);
        InputStream exporterJar = jar(exporterManifest, Collections.<String, String>emptyMap());
        Bundle exporter = context.installBundle("test:exporter", exporterJar);
        Manifest importerManifest = manifest("importer");
        importerManifest.getMainAttributes().putValue(Constants.IMPORT_PACKAGE, "com.acme.native");
        InputStream importerJar = jar(importerManifest, Collections.<String, String>emptyMap());
        Bundle importer = context.installBundle("test:importer", importerJar);

        assertStartFails(importer);
        assertEquals(Bundle.INSTALLED, exporter.getState());
    }

    @Test(timeout = 60000)
    public void findLibraryOfBundleClassLoaderReturnsExtractedFile() throws Exception {
        Bundle bundle = install("owner", PATH + MATCHING, entry(PATH, "owner"));
        bundle.start();

        String path = findLibrary(bundle, "acme");

        File file = new File(path);
        assertTrue(file.isAbsolute());
        assertEquals("owner", content(file));
    }

    @Test(timeout = 60000)
    public void findLibraryFindsLibraryOfAttachedFragment() throws Exception {
        Bundle host = installHost(Collections.<String, String>emptyMap());
        installFragment("fragment", PATH + MATCHING, entry(PATH, "fragment"));
        host.start();

        String path = findLibrary(host, "acme");

        File file = new File(path);
        assertEquals("fragment", content(file));
    }

    @Test(timeout = 60000)
    public void findLibraryUsesHostClauseBeforeFragments() throws Exception {
        installFragment("fragment", PATH + MATCHING, entry(PATH, "fragment"));
        Map<String, String> hostEntries = entry(PATH, "host");
        Manifest hostManifest = hostManifest();
        hostManifest.getMainAttributes().putValue(Constants.BUNDLE_NATIVECODE, PATH + MATCHING);
        InputStream hostJar = jar(hostManifest, hostEntries);
        Bundle host = context.installBundle("test:host", hostJar);
        host.start();

        String path = findLibrary(host, "acme");

        File file = new File(path);
        assertEquals("host", content(file));
    }

    @Test(timeout = 60000)
    public void findLibrarySearchesFragmentsInAscendingBundleIdOrder() throws Exception {
        installFragment("first", PATH + MATCHING, entry(PATH, "first"));
        installFragment("second", PATH + MATCHING, entry(PATH, "second"));
        installFragment("third", PATH + MATCHING, entry(PATH, "third"));
        Bundle host = installHost(Collections.<String, String>emptyMap());
        host.start();

        String path = findLibrary(host, "acme");

        File file = new File(path);
        assertEquals("first", content(file));
    }

    @Test(timeout = 60000)
    public void findLibraryReturnsNullForBundleWithoutNativeCode() throws Exception {
        Bundle bundle = installHost(entry(PATH, "host"));
        bundle.start();

        assertNull(findLibrary(bundle, "acme"));
    }

    @Test(timeout = 60000)
    public void bundleWithLibraryOfMatchingClauseResolves() throws Exception {
        Bundle bundle = install("owner", PATH + MATCHING, entry(PATH, "owner"));

        bundle.start();

        assertEquals(Bundle.ACTIVE, bundle.getState());
    }

    @Test(timeout = 60000)
    public void fragmentWithMissingLibraryDoesNotAttach() throws Exception {
        Bundle fragment =
                installFragment(
                        "fragment", PATH + MATCHING, Collections.<String, String>emptyMap());
        Bundle host = installHost(Collections.<String, String>emptyMap());

        host.start();

        assertEquals(Bundle.ACTIVE, host.getState());
        assertEquals(Bundle.INSTALLED, fragment.getState());
    }

    @Test(timeout = 60000)
    public void fragmentWithUnmatchedClauseDoesNotAttach() throws Exception {
        Bundle fragment =
                installFragment("fragment", UNMATCHED, Collections.<String, String>emptyMap());
        Bundle host = installHost(Collections.<String, String>emptyMap());

        host.start();

        assertEquals(Bundle.ACTIVE, host.getState());
        assertEquals(Bundle.INSTALLED, fragment.getState());
    }

    @Test(timeout = 60000)
    public void startReportsNativeCodeErrorWhenNoClauseMatches() throws Exception {
        Bundle bundle = install("unmatched", UNMATCHED, Collections.<String, String>emptyMap());

        assertNativeCodeError(bundle);
    }

    @Test(timeout = 60000)
    public void startReportsNativeCodeErrorWhenLibraryIsMissing() throws Exception {
        Bundle bundle = install("missing", PATH + MATCHING, Collections.<String, String>emptyMap());

        assertNativeCodeError(bundle);
    }

    @Test(timeout = 60000)
    public void bundleWithOptionalClauseStartsWhenNoClauseMatches() throws Exception {
        Bundle bundle =
                install("optional", UNMATCHED + ", *", Collections.<String, String>emptyMap());

        bundle.start();

        assertEquals(Bundle.ACTIVE, bundle.getState());
    }

    @Test(timeout = 60000)
    public void libraryOfClauseThatIsNotSelectedIsNotFound() throws Exception {
        String alpha = "lib/" + System.mapLibraryName("alpha");
        String beta = "lib/" + System.mapLibraryName("beta");
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put(alpha, "alpha");
        entries.put(beta, "beta");
        String header = alpha + MATCHING + ", " + beta + MATCHING + "; osversion=\"[2.0,9)\"";
        Bundle bundle = install("two", header, entries);
        bundle.start();

        String betaPath = findLibrary(bundle, "beta");
        String alphaPath = findLibrary(bundle, "alpha");

        File betaFile = new File(betaPath);
        assertEquals("beta", content(betaFile));
        assertNull(alphaPath);
    }

    @Test(timeout = 60000)
    public void missingLibraryFailsResolveWithOptionalClause() throws Exception {
        Bundle bundle =
                install("missing", PATH + MATCHING + ", *", Collections.<String, String>emptyMap());

        assertStartFails(bundle);
    }

    @Test(timeout = 60000)
    public void invalidEvaluatedFilterFailsResolve() throws Exception {
        String header = PATH + MATCHING + "; selection-filter=\"(invalid\", *";
        Bundle bundle = install("filter", header, entry(PATH, "filter"));

        assertEquals(Bundle.INSTALLED, bundle.getState());
        assertStartFails(bundle);
    }

    @Test(timeout = 60000)
    public void libraryOfFragmentClauseComesFromFragment() throws Exception {
        installFragment("fragment", PATH + MATCHING, entry(PATH, "fragment"));
        Bundle host = installHost(entry(PATH, "host"));
        host.start();

        String path = findLibrary(host, "acme");

        File file = new File(path);
        assertEquals("fragment", content(file));
    }

    private static void assertStartFails(Bundle bundle) {
        try {
            bundle.start();
            fail("The bundle started");
        } catch (BundleException expected) {
            assertEquals(Bundle.INSTALLED, bundle.getState());
        }
    }

    private static void assertNativeCodeError(Bundle bundle) {
        try {
            bundle.start();
            fail("The bundle started");
        } catch (BundleException be) {
            assertEquals(BundleException.NATIVECODE_ERROR, be.getType());
        }
    }

    private static String findLibrary(Bundle bundle, String name) throws Exception {
        Class<?> marker = bundle.loadClass(Marker.class.getName());
        ClassLoader classLoader = marker.getClassLoader();
        Method method = BundleClassLoader.class.getDeclaredMethod("findLibrary", String.class);
        method.setAccessible(true);

        return (String) method.invoke(classLoader, name);
    }

    private static String content(File file) throws Exception {
        byte[] bytes = Files.readAllBytes(file.toPath());

        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static Map<String, String> entry(String path, String content) {
        Map<String, String> result = new LinkedHashMap<>();
        result.put(path, content);
        return result;
    }

    private Bundle install(String name, String header, Map<String, String> entries)
            throws Exception {
        Manifest manifest = manifest(name);
        manifest.getMainAttributes().putValue(Constants.BUNDLE_NATIVECODE, header);
        InputStream bundleJar = jar(manifest, entries);

        return context.installBundle("test:" + name, bundleJar);
    }

    private Bundle installHost(Map<String, String> entries) throws Exception {
        Manifest hostManifest = hostManifest();
        InputStream hostJar = jar(hostManifest, entries);

        return context.installBundle("test:host", hostJar);
    }

    private static Manifest hostManifest() {
        return manifest("host");
    }

    private Bundle installFragment(String name, String header, Map<String, String> entries)
            throws Exception {
        Manifest manifest = manifest(name);
        manifest.getMainAttributes().putValue(Constants.FRAGMENT_HOST, "host");
        manifest.getMainAttributes().putValue(Constants.BUNDLE_NATIVECODE, header);
        InputStream fragmentJar = jar(manifest, entries);

        return context.installBundle("test:" + name, fragmentJar);
    }

    private static InputStream jar(Manifest manifest, Map<String, String> entries)
            throws Exception {
        String markerPath = Marker.class.getName().replace('.', '/') + ".class";

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            JarEntry markerEntry = new JarEntry(markerPath);
            out.putNextEntry(markerEntry);
            try (InputStream in =
                    NativeCodeTest.class.getClassLoader().getResourceAsStream(markerPath)) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    out.write(buffer, 0, count);
                }
            }
            out.closeEntry();

            for (Map.Entry<String, String> entry : entries.entrySet()) {
                JarEntry jarEntry = new JarEntry(entry.getKey());
                byte[] content = entry.getValue().getBytes(StandardCharsets.UTF_8);
                out.putNextEntry(jarEntry);
                out.write(content);
                out.closeEntry();
            }
        }
        byte[] jar = bytes.toByteArray();

        return new ByteArrayInputStream(jar);
    }
}
