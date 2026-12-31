// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.startIgnoringFailure;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.PackagePermission;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.permissionadmin.PermissionAdmin;
import org.osgi.service.permissionadmin.PermissionInfo;
import org.papoose.core.PapooseConstants;
import org.papoose.core.PapooseFrameworkFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.security.auth.x500.X500Principal;

/** Tests the signers that the framework gives for signed bundles. */
public class SignedBundleTest {
    private static final String MANIFEST = "META-INF/MANIFEST.MF";
    private static final String[] STORE_TYPES = {"FILE", "MEMORY"};
    private static final String[] SECOND_MANIFESTS = {
        "meta-inf/manifest.mf",
        "META-INF/Manifest.mf",
        "META-INF/MAN\u0130FEST.MF",
        "META-INF/MANIFEST.MF/"
    };
    private static final String DATA = "com/acme/shared/data.txt";
    private static final String ROOT_CLASS = "com.acme.root.RootType";
    private static final String NESTED_CLASS = "com.acme.nested.NestedType";
    private static final X500Principal SIGNER_ONE = new X500Principal("CN=Signer One,O=ACME,C=US");

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Framework framework;

    @After
    public void tearDown() throws Exception {
        if (framework != null) {
            framework.stop();
            framework.waitForStop(10000);
        }
    }

    @Test(timeout = 60000)
    public void signedBundleHasSignerCertificates() throws Exception {
        for (String storeType : new String[] {"FILE", "MEMORY"}) {
            BundleContext context = start(storeType, new HashMap<>());
            Bundle bundle = context.installBundle("test:signed", fixture("signed-rsa.jar"));

            Map<?, ?> signers = bundle.getSignerCertificates(Bundle.SIGNERS_ALL);

            assertEquals(storeType, 1, signers.size());
            X509Certificate signer = (X509Certificate) signers.keySet().iterator().next();
            List<?> chain = (List<?>) signers.get(signer);
            assertEquals(storeType, SIGNER_ONE, signer.getSubjectX500Principal());
            assertSame(storeType, signer, chain.get(0));

            stop();
        }
    }

    @Test(timeout = 60000)
    public void bundleWithMisplacedSignatureResourcesIsUnsigned() throws Exception {
        BundleContext context = start("FILE", new HashMap<>());
        byte[] signed = bytes(fixture("signed-rsa.jar"));
        Map<String, byte[]> entries = entries(signed);
        entries.put("META-INF/ONE.SF", entries.remove("META-INF/ONE.SF"));
        entries.put("META-INF/ONE.RSA", entries.remove("META-INF/ONE.RSA"));
        byte[] moved = zip(entries);

        Map<?, ?> signedSigners = signers(context, signed, Bundle.SIGNERS_ALL);
        Map<?, ?> movedSigners = signers(context, moved, Bundle.SIGNERS_ALL);

        assertEquals(1, signedSigners.size());
        assertTrue(movedSigners.isEmpty());
    }

    @Test(timeout = 60000)
    public void trustedSignersAreInTrustRepository() throws Exception {
        BundleContext context = start("FILE", trustRepository());

        byte[] rsa = bytes(fixture("signed-rsa.jar"));
        byte[] dsa = bytes(fixture("signed-dsa.jar"));

        Map<?, ?> rsaTrusted = signers(context, rsa, Bundle.SIGNERS_TRUSTED);
        Map<?, ?> dsaTrusted = signers(context, dsa, Bundle.SIGNERS_TRUSTED);
        Map<?, ?> dsaAll = signers(context, dsa, Bundle.SIGNERS_ALL);

        assertEquals(1, rsaTrusted.size());
        assertTrue(dsaTrusted.isEmpty());
        assertEquals(1, dsaAll.size());
    }

    @Test(timeout = 60000, expected = IllegalArgumentException.class)
    public void getSignerCertificatesRejectsUnknownSignersType() throws Exception {
        BundleContext context = start("FILE", new HashMap<>());
        Bundle bundle = context.installBundle("test:signed", fixture("signed-rsa.jar"));

        bundle.getSignerCertificates(0);
    }

    @Test(timeout = 60000)
    public void bundleWithOneInvalidSignatureIsUnsigned() throws Exception {
        BundleContext context = start("FILE", new HashMap<>());
        byte[] signed = bytes(fixture("signed-two.jar"));
        Map<String, byte[]> entries = entries(signed);
        entries.put("META-INF/TWO.DSA", entries.get("META-INF/ONE.RSA"));
        byte[] broken = zip(entries);

        Map<?, ?> signedSigners = signers(context, signed, Bundle.SIGNERS_ALL);
        Map<?, ?> brokenSigners = signers(context, broken, Bundle.SIGNERS_ALL);

        assertEquals(2, signedSigners.size());
        assertTrue(brokenSigners.isEmpty());
    }

    @Test(timeout = 60000)
    public void importerWithSignerFilterResolvesAgainstSignedExporter() throws Exception {
        assertEquals(Bundle.ACTIVE, importerState("(signer=CN=Signer One,O=ACME,C=US)"));
        assertEquals(Bundle.ACTIVE, importerState("(signer=CN=\\*,O=ACME,C=US)"));
        assertEquals(Bundle.INSTALLED, importerState("(signer=CN=\\*,O=Other,C=US)"));
    }

    @Test(timeout = 60000)
    public void signatureOfNestedJarIsIgnored() throws Exception {
        BundleContext context = start("FILE", new HashMap<>());
        byte[] changedData = "changed data".getBytes(StandardCharsets.UTF_8);
        Map<String, byte[]> nestedEntries = entries(bytes(fixture("signed-rsa.jar")));
        nestedEntries.put(DATA, changedData);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("nested.jar", zip(nestedEntries));
        Bundle bundle = context.installBundle("test:nested", jar(nestedManifest(), entries));

        URL resource = bundle.getResource(DATA);
        byte[] content;
        try (InputStream in = resource.openStream()) {
            content = bytes(in);
        }

        assertEquals(new String(changedData, StandardCharsets.UTF_8), new String(content, "UTF-8"));
        assertTrue(bundle.getSignerCertificates(Bundle.SIGNERS_ALL).isEmpty());
    }

    @Test(timeout = 60000)
    public void changedEntryOfSignedBundleIsReadable() throws Exception {
        for (String storeType : new String[] {"FILE", "MEMORY"}) {
            BundleContext context = start(storeType, new HashMap<>());
            byte[] changedData = "changed data".getBytes(StandardCharsets.UTF_8);
            Map<String, byte[]> entries = entries(bytes(fixture("signed-rsa.jar")));
            entries.put(DATA, changedData);
            byte[] changed = zip(entries);
            Bundle bundle = context.installBundle("test:changed", stream(changed));

            URL entry = bundle.getEntry(DATA);
            URL resource = bundle.getResource(DATA);
            byte[] entryContent;
            try (InputStream in = entry.openStream()) {
                entryContent = bytes(in);
            }
            byte[] resourceContent;
            try (InputStream in = resource.openStream()) {
                resourceContent = bytes(in);
            }

            assertArrayEquals(storeType, changedData, entryContent);
            assertArrayEquals(storeType, changedData, resourceContent);
            assertTrue(storeType, bundle.getSignerCertificates(Bundle.SIGNERS_ALL).isEmpty());

            stop();
        }
    }

    @Test(timeout = 60000)
    public void classChangedAfterSignerCheckIsNotLoaded() throws Exception {
        BundleContext context = start("FILE", new HashMap<>());
        Bundle unchanged = context.installBundle("test:classes", fixture("signed-classes.jar"));
        Certificate[] rootCertificates = certificates(unchanged, ROOT_CLASS);
        Certificate[] nestedCertificates = certificates(unchanged, NESTED_CLASS);
        unchanged.uninstall();
        Bundle changed = context.installBundle("test:changed", fixture("signed-classes.jar"));
        assertEquals(1, changed.getSignerCertificates(Bundle.SIGNERS_ALL).size());

        changeStoredArchives();

        assertEquals(1, rootCertificates.length);
        assertEquals(1, nestedCertificates.length);
        assertNotLoaded(changed, ROOT_CLASS);
        assertNotLoaded(changed, NESTED_CLASS);
    }

    @Test(timeout = 60000)
    public void secondManifestAfterSignatureFilesIsNotUsed() throws Exception {
        byte[] forged = forgedManifest();
        for (String name : SECOND_MANIFESTS) {
            for (int position : new int[] {3, 4, Integer.MAX_VALUE}) {
                byte[] jar = insert(bytes(fixture("signed-classes.jar")), position, name, forged);

                assertVerifiedManifestIsUsed(name + " at " + position, jar);
                assertVerifiedManifestIsUsed(name + " first in directory", reverseDirectory(jar));
            }
        }
    }

    @Test(timeout = 60000)
    public void secondManifestThatIsNotReadableIsIgnored() throws Exception {
        byte[] invalid = "no manifest\n\n".getBytes(StandardCharsets.UTF_8);
        byte[] signed = bytes(fixture("signed-classes.jar"));
        byte[] jar = insert(signed, Integer.MAX_VALUE, "meta-inf/manifest.mf", invalid);

        assertVerifiedManifestIsUsed("last in directory", jar);
        assertVerifiedManifestIsUsed("first in directory", reverseDirectory(jar));
    }

    @Test(timeout = 60000)
    public void secondManifestWithStandardNameIsNotUsed() throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> entry :
                entries(bytes(fixture("signed-classes.jar"))).entrySet()) {
            String name = entry.getKey();
            entries.put(MANIFEST.equals(name) ? "meta-inf/manifest.mf" : name, entry.getValue());
        }
        entries.put(MANIFEST, forgedManifest());
        byte[] jar = zip(entries);

        assertVerifiedManifestIsUsed("last in directory", jar);
        assertVerifiedManifestIsUsed("first in directory", reverseDirectory(jar));
    }

    @Test(timeout = 60000)
    public void bundleWithSecondManifestBeforeSignatureFilesIsUnsigned() throws Exception {
        for (String storeType : new String[] {"FILE", "MEMORY"}) {
            BundleContext context = start(storeType, new HashMap<>());
            for (int position = 0; position < 3; position++) {
                byte[] signed = bytes(fixture("signed-classes.jar"));
                byte[] jar = insert(signed, position, "meta-inf/manifest.mf", forgedManifest());

                Map<?, ?> signers = signers(context, jar, Bundle.SIGNERS_ALL);
                Map<?, ?> reordered = signers(context, reverseDirectory(jar), Bundle.SIGNERS_ALL);

                assertTrue(storeType + " " + position, signers.isEmpty());
                assertTrue(storeType + " " + position, reordered.isEmpty());
            }
            stop();
        }
    }

    @Test(timeout = 60000)
    public void secondManifestInNestedJarMakesBundleUnsigned() throws Exception {
        for (String storeType : new String[] {"FILE", "MEMORY"}) {
            BundleContext context = start(storeType, new HashMap<>());
            Map<String, byte[]> entries = entries(bytes(fixture("signed-classes.jar")));
            byte[] nested =
                    insert(
                            entries.get("nested.jar"),
                            Integer.MAX_VALUE,
                            "meta-inf/manifest.mf",
                            forgedManifest());
            entries.put("nested.jar", nested);

            Map<?, ?> signers = signers(context, zip(entries), Bundle.SIGNERS_ALL);

            assertTrue(storeType, signers.isEmpty());

            stop();
        }
    }

    @Test(timeout = 60000)
    public void nestedJarClassSharesProtectionDomainOfBundle() throws Exception {
        for (String storeType : new String[] {"FILE", "MEMORY"}) {
            BundleContext context = start(storeType, new HashMap<>());
            Map<String, byte[]> nestedEntries = new LinkedHashMap<>();
            nestedEntries.put(classPath(NestedType.class), classBytes(NestedType.class));
            Map<String, byte[]> entries = new LinkedHashMap<>();
            entries.put(classPath(RootType.class), classBytes(RootType.class));
            entries.put("nested.jar", zip(nestedEntries));
            Bundle bundle = context.installBundle("test:domain", jar(nestedManifest(), entries));

            Class<?> rootType = bundle.loadClass(RootType.class.getName());
            Class<?> nestedType = bundle.loadClass(NestedType.class.getName());

            assertSame(storeType, rootType.getProtectionDomain(), nestedType.getProtectionDomain());

            stop();
        }
    }

    @Test(timeout = 60000)
    public void unsignedClassWithDirectoryNameHasNoSigner() throws Exception {
        byte[] signed = bytes(fixture("signed-classes.jar"));
        String name = classPath(RootType.class) + "/";
        byte[] jar = insert(signed, Integer.MAX_VALUE, name, classBytes(RootType.class));

        for (String storeType : STORE_TYPES) {
            BundleContext context = start(storeType, new HashMap<>());
            Bundle bundle = context.installBundle("test:directory", stream(jar));

            Certificate[] certificates = certificates(bundle, RootType.class.getName());

            assertTrue(storeType, bundle.getSignerCertificates(Bundle.SIGNERS_ALL).isEmpty());
            assertNull(storeType, certificates);

            stop();
        }
    }

    @Test(timeout = 60000)
    public void emptyDirectoryKeepsBundleSigned() throws Exception {
        for (String name : new String[] {"META-INF/", "META-INF/sub/", "com/acme/empty/"}) {
            byte[] signed = bytes(fixture("signed-classes.jar"));
            byte[] jar = insert(signed, Integer.MAX_VALUE, name, new byte[0]);

            assertVerifiedManifestIsUsed(name, jar);
        }
    }

    @Test(timeout = 60000)
    public void bundleWhoseDirectoryGivesOtherManifestIsUnsigned() throws Exception {
        Map<String, byte[]> entries = entries(bytes(fixture("signed-classes.jar")));
        byte[] verified = entries.put(MANIFEST, forgedManifest());
        String other = "META-INF/X";
        byte[] jar = insert(zip(entries), 3, other, verified);
        byte[] exchanged = exchangeInDirectory(jar, MANIFEST, other);

        for (String storeType : STORE_TYPES) {
            BundleContext context = start(storeType, new HashMap<>());

            Map<?, ?> signers = signers(context, exchanged, Bundle.SIGNERS_ALL);

            assertTrue(storeType, signers.isEmpty());

            stop();
        }
    }

    @Test(timeout = 60000)
    public void bundleWhoseDirectoryGivesOtherNameIsUnsigned() throws Exception {
        byte[] signed = bytes(fixture("signed-classes.jar"));
        String name = "META-INF/data.txt";
        byte[] jar = insert(signed, Integer.MAX_VALUE, name, new byte[] {1});
        String text = new String(jar, StandardCharsets.ISO_8859_1);
        int central = text.lastIndexOf(name);
        String renamed = text.substring(0, central) + "META-INF/DATA.txt";
        byte[] changed =
                (renamed + text.substring(central + name.length()))
                        .getBytes(StandardCharsets.ISO_8859_1);

        for (String storeType : STORE_TYPES) {
            BundleContext context = start(storeType, new HashMap<>());

            Map<?, ?> signers = signers(context, changed, Bundle.SIGNERS_ALL);

            assertTrue(storeType, signers.isEmpty());

            stop();
        }
    }

    @Test(timeout = 60000)
    public void unverifiedEntryOfSignedBundleIsNotReadable() throws Exception {
        String verifiedName = "meta-inf/manifest.mf";
        Map<String, byte[]> entries = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> entry :
                entries(bytes(fixture("signed-classes.jar"))).entrySet()) {
            String name = entry.getKey();
            entries.put(MANIFEST.equals(name) ? verifiedName : name, entry.getValue());
        }
        entries.put(MANIFEST, forgedManifest());
        entries.put("META-INF/data.txt/", new byte[] {1});
        byte[] jar = zip(entries);

        for (String storeType : STORE_TYPES) {
            BundleContext context = start(storeType, new HashMap<>());
            Bundle bundle = context.installBundle("test:unverified", stream(jar));

            byte[] verified;
            try (InputStream in = bundle.getEntry(verifiedName).openStream()) {
                verified = bytes(in);
            }

            assertEquals(storeType, 1, bundle.getSignerCertificates(Bundle.SIGNERS_ALL).size());
            assertArrayEquals(storeType, entries.get(verifiedName), verified);
            assertNotReadable(storeType, bundle.getEntry(MANIFEST));
            assertNotReadable(storeType, bundle.getResource(MANIFEST));
            assertNull(storeType, bundle.getEntry("META-INF/data.txt"));
            assertNull(storeType, bundle.getResource("META-INF/data.txt"));
            assertNotReadable(storeType, bundle.getEntry("META-INF/data.txt/"));

            stop();
        }
    }

    @Test(timeout = 60000)
    public void verifiedEntryIsReadableIfDirectoryHasItsName() throws Exception {
        Map<String, byte[]> entries = entries(bytes(fixture("signed-classes.jar")));
        byte[] verified = entries.get("META-INF/ONE.SF");
        for (int position : new int[] {1, Integer.MAX_VALUE}) {
            byte[] jar = insert(zip(entries), position, "META-INF/ONE.SF/", new byte[0]);

            for (String storeType : STORE_TYPES) {
                BundleContext context = start(storeType, new HashMap<>());
                Bundle bundle = context.installBundle("test:shadow", stream(jar));

                byte[] content;
                try (InputStream in = bundle.getResource("META-INF/ONE.SF").openStream()) {
                    content = bytes(in);
                }

                assertArrayEquals(storeType, verified, content);

                stop();
            }
        }
    }

    @Test(timeout = 60000)
    public void directoryDoesNotHideVerifiedClass() throws Exception {
        String name = classPath(ROOT_CLASS);
        byte[] signed = bytes(fixture("signed-classes.jar"));
        byte[] jar = insert(signed, 3, name + "/", new byte[0]);

        for (String storeType : STORE_TYPES) {
            BundleContext context = start(storeType, new HashMap<>());
            Bundle bundle = context.installBundle("test:hidden", stream(jar));

            assertEquals(storeType, 1, bundle.getSignerCertificates(Bundle.SIGNERS_ALL).size());
            assertEquals(storeType, 1, certificates(bundle, ROOT_CLASS).length);
            byte[] content;
            try (InputStream in = bundle.getEntry(name).openStream()) {
                content = bytes(in);
            }
            assertArrayEquals(storeType, entries(signed).get(name), content);

            stop();
        }
    }

    @Test(timeout = 60000)
    public void emptyDirectoryDoesNotReplaceContentOfNestedJar() throws Exception {
        String name = "com/acme/policy.txt";
        byte[] policy = "deny".getBytes(StandardCharsets.UTF_8);
        String className = NestedType.class.getName();
        Map<String, byte[]> nestedEntries = new LinkedHashMap<>();
        nestedEntries.put(name, policy);
        nestedEntries.put(classPath(className), classBytes(NestedType.class));
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("nested.jar", zip(nestedEntries));
        byte[] signed = sign(bytes(jar(nestedManifest(), entries)));
        byte[] first = insert(signed, Integer.MAX_VALUE, name + "/", new byte[0]);
        byte[] jar = insert(first, Integer.MAX_VALUE, classPath(className) + "/", new byte[0]);

        for (String storeType : STORE_TYPES) {
            BundleContext context = start(storeType, new HashMap<>());
            Bundle bundle = context.installBundle("test:replaced", stream(jar));

            byte[] content;
            try (InputStream in = bundle.getResource(name).openStream()) {
                content = bytes(in);
            }

            assertArrayEquals(storeType, policy, content);
            assertEquals(storeType, 1, certificates(bundle, className).length);
            assertEquals(storeType, 1, bundle.getSignerCertificates(Bundle.SIGNERS_ALL).size());

            stop();
        }
    }

    @Test(timeout = 60000)
    public void emptyDirectoryDoesNotReplaceRemovedFile() throws Exception {
        String library = "lib/libacme.so";
        String classFile = classPath(ROOT_CLASS);
        Map<String, byte[]> entries = entries(bytes(fixture("signed-classes.jar")));
        entries.remove(library);
        entries.remove(classFile);
        entries.put(library + "/", new byte[0]);
        entries.put(classFile + "/", new byte[0]);
        byte[] jar = zip(entries);

        for (String storeType : STORE_TYPES) {
            BundleContext context = start(storeType, new HashMap<>());
            Bundle bundle = context.installBundle("test:removed", stream(jar));

            assertEquals(storeType, 1, bundle.getSignerCertificates(Bundle.SIGNERS_ALL).size());
            assertNull(storeType, bundle.getResource(library));
            assertNull(storeType, bundle.getEntry(library));
            assertNull(storeType, bundle.getEntry("lib//libacme.so"));
            assertNull(storeType, bundle.getEntry("lib/libacme.s*"));
            assertNull(storeType, bundle.getResource(classFile));
            assertNotLoaded(bundle, ROOT_CLASS);

            stop();
        }
    }

    @Test(timeout = 60000)
    public void directoriesOfSignedBundleAreAvailable() throws Exception {
        byte[] signed = bytes(fixture("signed-classes.jar"));
        byte[] jar = insert(signed, Integer.MAX_VALUE, "empty/", new byte[0]);

        for (String storeType : STORE_TYPES) {
            BundleContext context = start(storeType, new HashMap<>());
            Bundle bundle = context.installBundle("test:directories", stream(jar));

            assertEquals(storeType, 1, bundle.getSignerCertificates(Bundle.SIGNERS_ALL).size());
            assertNotNull(storeType, bundle.findEntries("/", "empty", false));
            assertNull(storeType, bundle.getEntry("empty"));
            assertNull(storeType, bundle.getEntry("/empty"));
            for (String name : new String[] {"empty/", "com/acme/root/", "com/acme/root"}) {
                for (URL url : new URL[] {bundle.getResource(name), bundle.getEntry(name)}) {
                    try (InputStream in = url.openStream()) {
                        assertEquals(storeType + " " + name, -1, in.read());
                    }
                }
            }

            stop();
        }
    }

    @Test(timeout = 60000)
    public void directoryWithNameOfSignedFileIsReadable() throws Exception {
        byte[] content = {1};
        Map<String, byte[]> nestedEntries = new LinkedHashMap<>();
        nestedEntries.put("notice", content);
        nestedEntries.put("notice/", new byte[0]);
        nestedEntries.put("notice/b.txt", content);
        nestedEntries.put("empty", content);
        nestedEntries.put("empty/", new byte[0]);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("license", content);
        entries.put("license/", new byte[0]);
        entries.put("license/a.txt", content);
        entries.put("nested.jar", zip(nestedEntries));
        byte[] signed = sign(bytes(jar(nestedManifest(), entries)));

        for (String storeType : STORE_TYPES) {
            BundleContext context = start(storeType, new HashMap<>());
            Bundle bundle = context.installBundle("test:names", stream(signed));

            assertEquals(storeType, 1, bundle.getSignerCertificates(Bundle.SIGNERS_ALL).size());
            for (String name : new String[] {"license", "notice", "empty"}) {
                try (InputStream in = bundle.getResource(name).openStream()) {
                    assertArrayEquals(storeType + " " + name, content, bytes(in));
                }
                try (InputStream in = bundle.getResource(name + "/").openStream()) {
                    assertEquals(storeType + " " + name, -1, in.read());
                }
            }

            stop();
        }
    }

    @Test(timeout = 60000)
    public void bundleWithInvalidLocalHeaderNameIsReadable() throws Exception {
        byte[] jar = bytes(fixture("signed-classes.jar"));
        jar[new String(jar, StandardCharsets.ISO_8859_1).indexOf("lib/libacme.so")] = (byte) 0xFF;
        BundleContext context = start("FILE", new HashMap<>());
        Bundle bundle = context.installBundle("test:invalid", stream(jar));

        assertNotNull(bundle.getEntry("com/acme/root"));
        assertNotNull(bundle.getResource("com/acme/root"));
        assertNull(certificates(bundle, ROOT_CLASS));
    }

    @Test(timeout = 60000)
    public void emptiedClassWithNameOfDirectoryIsNotReadable() throws Exception {
        String name = classPath(ROOT_CLASS);
        byte[] signed = bytes(fixture("signed-classes.jar"));
        byte[] jar = insert(signed, Integer.MAX_VALUE, name + "/", new byte[0]);
        int data = new String(jar, StandardCharsets.ISO_8859_1).indexOf(name) + name.length();
        byte[] emptyDeflateStream = {3, 0};
        BundleContext context = start("FILE", new HashMap<>());
        Bundle bundle = context.installBundle("test:emptied", stream(jar));
        assertEquals(1, bundle.getSignerCertificates(Bundle.SIGNERS_ALL).size());

        List<Path> archives = storedJars();
        for (Path archive : archives) {
            byte[] content = Files.readAllBytes(archive);
            if (Arrays.equals(jar, content)) {
                System.arraycopy(emptyDeflateStream, 0, content, data, 2);
                Files.write(archive, content, StandardOpenOption.WRITE);
            }
        }

        assertNotReadable("FILE", bundle.getResource(name));
    }

    @Test(timeout = 60000)
    public void classOfUnverifiedNestedJarIsNotLoaded() throws Exception {
        String name = "META-INF/nested.jar";
        Map<String, byte[]> nestedEntries = new LinkedHashMap<>();
        nestedEntries.put(classPath(NestedType.class), classBytes(NestedType.class));
        Manifest manifest = manifest("org.papoose.test.unverified");
        manifest.getMainAttributes().putValue("Bundle-ClassPath", ".," + name);
        byte[] signed = sign(bytes(jar(manifest, new LinkedHashMap<>())));
        byte[] jar = insert(signed, Integer.MAX_VALUE, name, zip(nestedEntries));

        for (String storeType : STORE_TYPES) {
            BundleContext context = start(storeType, new HashMap<>());

            Bundle bundle = context.installBundle("test:unverified", stream(jar));

            assertEquals(storeType, 1, bundle.getSignerCertificates(Bundle.SIGNERS_ALL).size());
            assertNull(storeType, bundle.getResource(classPath(NestedType.class)));
            assertNotReadable(storeType, bundle.getEntry(name));
            assertNotLoaded(bundle, NestedType.class.getName());

            stop();
        }
    }

    @Test(timeout = 60000)
    public void unverifiedClassPathDirectoryIsNotUsed() throws Exception {
        String directory = "META-INF/classes";
        Manifest manifest = manifest("org.papoose.test.unverified.directory");
        manifest.getMainAttributes().putValue("Bundle-ClassPath", directory);
        byte[] signed = sign(bytes(jar(manifest, new LinkedHashMap<>())));
        byte[] jar = insert(signed, Integer.MAX_VALUE, directory + "/", new byte[1]);

        for (String storeType : STORE_TYPES) {
            BundleContext context = start(storeType, new HashMap<>());

            Bundle bundle = context.installBundle("test:unverified.directory", stream(jar));

            assertEquals(storeType, 1, bundle.getSignerCertificates(Bundle.SIGNERS_ALL).size());
            assertNull(storeType, bundle.getResource("/"));

            stop();
        }
    }

    @Test(timeout = 60000)
    public void nestedJarWithTwoManifestsWorksInSignedBundle() throws Exception {
        String otherName = "META-INF/MANIFEST.MX";
        Map<String, byte[]> nestedEntries = new LinkedHashMap<>();
        nestedEntries.put(MANIFEST, titleManifest("first"));
        nestedEntries.put(otherName, titleManifest("last"));
        nestedEntries.put(classPath(NestedType.class), classBytes(NestedType.class));
        String text = new String(zip(nestedEntries), StandardCharsets.ISO_8859_1);
        byte[] nested = text.replace(otherName, MANIFEST).getBytes(StandardCharsets.ISO_8859_1);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("nested.jar", nested);
        byte[] unsigned = bytes(jar(nestedManifest(), entries));
        byte[] signed = sign(unsigned);

        for (String storeType : STORE_TYPES) {
            BundleContext context = start(storeType, new HashMap<>());
            Bundle bundle = context.installBundle("test:nested", stream(unsigned));
            Class<?> unsignedType = bundle.loadClass(NestedType.class.getName());
            bundle.uninstall();
            bundle = context.installBundle("test:nested", stream(signed));

            Class<?> signedType = bundle.loadClass(NestedType.class.getName());

            assertEquals(storeType, 1, bundle.getSignerCertificates(Bundle.SIGNERS_ALL).size());
            assertEquals(
                    storeType,
                    unsignedType.getPackage().getImplementationTitle(),
                    signedType.getPackage().getImplementationTitle());

            stop();
        }
    }

    /** A class at the root of a test bundle. */
    public static class RootType {}

    /** A class in the nested jar of a test bundle. */
    public static class NestedType {}

    /** Installs a bundle in each store. The bundle is signed and uses its verified manifest. */
    private void assertVerifiedManifestIsUsed(String message, byte[] jar) throws Exception {
        for (String storeType : new String[] {"FILE", "MEMORY"}) {
            String description = storeType + " " + message;
            BundleContext context = start(storeType, new HashMap<>());
            Bundle bundle = context.installBundle("test:manifests", stream(jar));

            Class<?> type = bundle.loadClass(ROOT_CLASS);

            assertEquals(description, 1, bundle.getSignerCertificates(Bundle.SIGNERS_ALL).size());
            assertEquals(description, 1, certificates(bundle, ROOT_CLASS).length);
            assertNull(description, type.getPackage().getImplementationTitle());
            assertEquals(description, "org.papoose.test.signed.classes", bundle.getSymbolicName());

            stop();
        }
    }

    private static void assertNotReadable(String message, URL url) {
        try (InputStream in = url.openStream()) {
            fail(message + " gives " + bytes(in).length + " bytes of " + url);
        } catch (IOException ioe) {
            // The store rejects content that the signer check did not verify.
        }
    }

    private static byte[] titleManifest(String title) throws IOException {
        Manifest manifest = manifest("org.papoose.test.title");
        manifest.getMainAttributes().putValue("Implementation-Title", title);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        manifest.write(bytes);

        return bytes.toByteArray();
    }

    /** Signs a jar with a new key. */
    private byte[] sign(byte[] jar) throws Exception {
        Path directory = storage.newFolder().toPath();
        Path file = directory.resolve("bundle.jar");
        String keyStore = directory.resolve("keys.jks").toString();
        Files.write(file, jar);

        run(
                "keytool",
                "-genkeypair",
                "-keystore",
                keyStore,
                "-storepass",
                "changeit",
                "-keypass",
                "changeit",
                "-alias",
                "test",
                "-keyalg",
                "RSA",
                "-dname",
                SIGNER_ONE.getName());
        run("jarsigner", "-keystore", keyStore, "-storepass", "changeit", file.toString(), "test");

        return Files.readAllBytes(file);
    }

    /** Runs a tool of the JDK. */
    private void run(String tool, String... arguments) throws Exception {
        // On Java 8, java.home is the jre directory of the JDK.
        File home = new File(System.getProperty("java.home"));
        File directory = "jre".equals(home.getName()) ? home.getParentFile() : home;
        List<String> command = new ArrayList<>();
        command.add(new File(directory, "bin/" + tool).getPath());
        command.addAll(Arrays.asList(arguments));
        File output = storage.newFile();
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.redirectErrorStream(true);
        builder.redirectOutput(output);

        int status = builder.start().waitFor();

        String log = new String(Files.readAllBytes(output.toPath()), StandardCharsets.UTF_8);
        assertEquals(log, 0, status);
    }

    /**
     * Exchanges the checksums, the sizes and the offsets of two entries in the central directory.
     */
    private static byte[] exchangeInDirectory(byte[] jar, String first, String second) {
        ByteBuffer in = ByteBuffer.wrap(jar).order(ByteOrder.LITTLE_ENDIAN);
        byte[] result = jar.clone();
        int firstHeader = directoryHeader(in, first);
        int secondHeader = directoryHeader(in, second);

        System.arraycopy(jar, firstHeader + 16, result, secondHeader + 16, 12);
        System.arraycopy(jar, secondHeader + 16, result, firstHeader + 16, 12);
        System.arraycopy(jar, firstHeader + 42, result, secondHeader + 42, 4);
        System.arraycopy(jar, secondHeader + 42, result, firstHeader + 42, 4);

        return result;
    }

    private static int directoryHeader(ByteBuffer jar, String name) {
        int end = jar.capacity() - 22;
        int header = jar.getInt(end + 16);
        while (header < end) {
            int nameLength = jar.getShort(header + 28);
            String found = new String(jar.array(), header + 46, nameLength, StandardCharsets.UTF_8);
            if (name.equals(found)) {
                return header;
            }
            header += 46 + nameLength + jar.getShort(header + 30) + jar.getShort(header + 32);
        }

        throw new IllegalArgumentException("Missing entry " + name);
    }

    private static byte[] forgedManifest() throws IOException {
        Manifest manifest = manifest("org.papoose.test.forged");
        manifest.getMainAttributes().putValue("Implementation-Title", "FORGED");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        manifest.write(bytes);

        return bytes.toByteArray();
    }

    /** Inserts an entry before the entry at a position, or at the end. */
    private static byte[] insert(byte[] jar, int position, String name, byte[] content)
            throws IOException {
        Map<String, byte[]> result = new LinkedHashMap<>();
        int index = 0;
        for (Map.Entry<String, byte[]> entry : entries(jar).entrySet()) {
            if (index == position) {
                result.put(name, content);
            }
            result.put(entry.getKey(), entry.getValue());
            index++;
        }
        result.putIfAbsent(name, content);

        return zip(result);
    }

    /** Reverses the central directory. The order of the local headers stays the same. */
    private static byte[] reverseDirectory(byte[] jar) {
        ByteBuffer in = ByteBuffer.wrap(jar).order(ByteOrder.LITTLE_ENDIAN);
        int end = jar.length - 22;
        int start = in.getInt(end + 16);
        byte[] result = jar.clone();

        int target = end;
        for (int header = start; header < end; ) {
            int length =
                    46
                            + in.getShort(header + 28)
                            + in.getShort(header + 30)
                            + in.getShort(header + 32);
            target -= length;
            System.arraycopy(jar, header, result, target, length);
            header += length;
        }

        return result;
    }

    private static Certificate[] certificates(Bundle bundle, String className) throws Exception {
        Class<?> type = bundle.loadClass(className);

        return type.getProtectionDomain().getCodeSource().getCertificates();
    }

    private static void assertNotLoaded(Bundle bundle, String className) throws Exception {
        try {
            Class<?> type = bundle.loadClass(className);
            Object instance = type.getConstructor().newInstance();
            Certificate[] certificates =
                    type.getProtectionDomain().getCodeSource().getCertificates();
            fail("Loaded " + instance + " class with " + certificates.length + " certificates");
        } catch (ClassNotFoundException cnfe) {
            // The bundle does not give the class.
        }
    }

    /** Changes the classes of each JAR file below the storage directory in place. */
    private void changeStoredArchives() throws IOException {
        for (Path file : storedJars()) {
            String content = new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
            byte[] changed =
                    content.replace("original", "modified").getBytes(StandardCharsets.ISO_8859_1);
            Files.write(file, changed, StandardOpenOption.WRITE);
        }
    }

    private List<Path> storedJars() throws IOException {
        try (Stream<Path> paths = Files.walk(storage.getRoot().toPath())) {
            return paths.filter(path -> path.toString().endsWith(".jar"))
                    .collect(Collectors.toList());
        }
    }

    private int importerState(String signerFilter) throws Exception {
        Map<String, String> configuration = trustRepository();
        configuration.put(PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES, "permission-admin");
        configuration.put("permission-admin", "org.papoose.core.PermissionAdminImpl");
        BundleContext context = start("MEMORY", configuration);
        ServiceReference reference = context.getServiceReference(PermissionAdmin.class.getName());
        PermissionAdmin permissionAdmin = (PermissionAdmin) context.getService(reference);
        Manifest manifest = manifest("org.papoose.test.importer");
        manifest.getMainAttributes().putValue("Import-Package", "com.acme.shared");
        context.installBundle("test:exporter", fixture("signed-rsa.jar"));
        Bundle importer =
                context.installBundle("test:importer", jar(manifest, new LinkedHashMap<>()));
        permissionAdmin.setPermissions(
                "test:importer",
                new PermissionInfo[] {
                    new PermissionInfo(
                            PackagePermission.class.getName(),
                            signerFilter,
                            PackagePermission.IMPORT)
                });

        startIgnoringFailure(importer);
        int state = importer.getState();

        stop();

        return state;
    }

    /**
     * Installs a bundle, reads its signers and uninstalls it. The fixtures share one symbolic name
     * and version, so only one of them can be installed at a time.
     */
    private static Map<?, ?> signers(BundleContext context, byte[] jar, int signersType)
            throws Exception {
        Bundle bundle = context.installBundle("test:signers", stream(jar));
        Map<?, ?> signers = bundle.getSignerCertificates(signersType);
        bundle.uninstall();

        return signers;
    }

    private BundleContext start(String storeType, Map<String, String> properties) throws Exception {
        Map<String, String> configuration = new HashMap<>(properties);
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_STORE_TYPE, storeType);
        if ("FILE".equals(storeType)) {
            File directory = storage.newFolder();
            configuration.put(Constants.FRAMEWORK_STORAGE, directory.getAbsolutePath());
        }

        framework = new PapooseFrameworkFactory().newFramework(configuration);
        framework.init();
        framework.start();

        return framework.getBundleContext();
    }

    private void stop() throws Exception {
        framework.stop();
        framework.waitForStop(10000);
        framework = null;
    }

    private static Map<String, String> trustRepository() throws Exception {
        URL url = SignedBundleTest.class.getClassLoader().getResource("signers.jks");
        File file = new File(url.toURI());
        Map<String, String> configuration = new HashMap<>();
        configuration.put(Constants.FRAMEWORK_TRUST_REPOSITORIES, file.getAbsolutePath());

        return configuration;
    }

    private static Manifest nestedManifest() {
        Manifest manifest = manifest("org.papoose.test.nested");
        manifest.getMainAttributes().putValue("Bundle-ClassPath", ".,nested.jar");

        return manifest;
    }

    private static InputStream fixture(String name) {
        return SignedBundleTest.class.getClassLoader().getResourceAsStream(name);
    }

    private static String classPath(Class<?> type) {
        String className = type.getName();

        return classPath(className);
    }

    private static String classPath(String className) {
        return className.replace('.', '/') + ".class";
    }

    private static byte[] classBytes(Class<?> type) throws IOException {
        String path = classPath(type);
        try (InputStream in = SignedBundleTest.class.getClassLoader().getResourceAsStream(path)) {
            return bytes(in);
        }
    }

    private static InputStream jar(Manifest manifest, Map<String, byte[]> entries)
            throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                out.putNextEntry(new JarEntry(entry.getKey()));
                out.write(entry.getValue());
                out.closeEntry();
            }
        }

        return stream(bytes.toByteArray());
    }

    private static Map<String, byte[]> entries(byte[] jar) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(jar))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                entries.put(entry.getName(), bytes(in));
            }
        }

        return entries;
    }

    private static byte[] zip(Map<String, byte[]> entries) throws IOException {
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

    private static InputStream stream(byte[] bytes) {
        return new ByteArrayInputStream(bytes);
    }

    private static byte[] bytes(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = in.read(buffer)) != -1) {
            out.write(buffer, 0, count);
        }

        return out.toByteArray();
    }
}
