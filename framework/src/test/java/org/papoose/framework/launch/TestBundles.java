// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.FrameworkListener;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;
import org.papoose.core.PapooseConstants;
import org.papoose.core.PapooseFrameworkFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/** Creates frameworks and bundle jars for the framework tests. */
final class TestBundles {
    private TestBundles() {}

    /**
     * Creates and starts a framework with a file store, the Start Level service and the Package
     * Admin service. The Start Level service needs a file store.
     *
     * @param storage the empty directory of the file store
     * @return the started framework
     * @throws BundleException if the framework does not start
     */
    static Framework startFrameworkWithServices(File storage) throws BundleException {
        Map<String, String> configuration = new HashMap<>();
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_STORE_TYPE, "FILE");
        configuration.put(Constants.FRAMEWORK_STORAGE, storage.getAbsolutePath());
        configuration.put(
                PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES, "start-level,package-admin");
        configuration.put("start-level", "org.papoose.core.StartLevelImpl");
        configuration.put("package-admin", "org.papoose.core.PackageAdminImpl");

        Framework framework = new PapooseFrameworkFactory().newFramework(configuration);
        framework.init();
        framework.start();

        return framework;
    }

    /**
     * Creates a framework with a file store. The framework is not initialized.
     *
     * @param storage the directory of the file store
     * @param properties more framework properties, which replace the properties of this method
     * @return the framework
     */
    static Framework newFramework(File storage, Map<String, String> properties) {
        Map<String, String> configuration = new HashMap<>();
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_STORE_TYPE, "FILE");
        configuration.put(Constants.FRAMEWORK_STORAGE, storage.getAbsolutePath());
        configuration.putAll(properties);

        return new PapooseFrameworkFactory().newFramework(configuration);
    }

    /**
     * Returns the framework properties that configure the Start Level service and the Package Admin
     * service as boot level services.
     *
     * @return a new modifiable map of the properties
     */
    static Map<String, String> servicesConfiguration() {
        Map<String, String> configuration = new HashMap<>();
        configuration.put(
                PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES, "start-level,package-admin");
        configuration.put("start-level", "org.papoose.core.StartLevelImpl");
        configuration.put("package-admin", "org.papoose.core.PackageAdminImpl");

        return configuration;
    }

    /**
     * Stops a framework and waits up to 10 seconds for the stop.
     *
     * @param framework the framework to stop
     * @return the event that {@link Framework#waitForStop(long)} returns
     * @throws BundleException if the stop fails
     * @throws InterruptedException if an interrupt stops the wait
     */
    static FrameworkEvent stopAndWait(Framework framework)
            throws BundleException, InterruptedException {
        framework.stop();

        return framework.waitForStop(10000);
    }

    /**
     * Creates a manifest for bundle manifest version 2 with bundle version 1.0.0.
     *
     * @param symbolicName the value of the Bundle-SymbolicName header
     * @return the manifest
     */
    static Manifest manifest(String symbolicName) {
        return manifest(symbolicName, "1.0.0");
    }

    /**
     * Creates a manifest for bundle manifest version 2.
     *
     * @param symbolicName the value of the Bundle-SymbolicName header
     * @param version the value of the Bundle-Version header
     * @return the manifest
     */
    static Manifest manifest(String symbolicName, String version) {
        Manifest manifest = legacyManifest();
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Bundle-ManifestVersion", "2");
        attributes.putValue("Bundle-SymbolicName", symbolicName);
        attributes.putValue("Bundle-Version", version);

        return manifest;
    }

    /**
     * Creates a manifest that has only the Manifest-Version header.
     *
     * @return the manifest
     */
    static Manifest legacyManifest() {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");

        return manifest;
    }

    /**
     * Creates a jar with a manifest and the class files of classes.
     *
     * @param manifest the manifest of the jar
     * @param classes the classes whose class files go into the jar
     * @return a stream of the jar bytes
     * @throws IOException if a class file cannot be read
     */
    static InputStream jar(Manifest manifest, Class<?>... classes) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            for (Class<?> type : classes) {
                String path = type.getName().replace('.', '/') + ".class";
                out.putNextEntry(new JarEntry(path));
                try (InputStream in =
                        TestBundles.class.getClassLoader().getResourceAsStream(path)) {
                    byte[] buffer = new byte[4096];
                    int count;
                    while ((count = in.read(buffer)) != -1) {
                        out.write(buffer, 0, count);
                    }
                }
                out.closeEntry();
            }
        }

        return new ByteArrayInputStream(bytes.toByteArray());
    }

    /**
     * Creates a jar with a manifest and one text entry.
     *
     * @param manifest the manifest of the jar
     * @param path the path of the entry in the jar
     * @param text the content of the entry, in UTF-8
     * @return a stream of the jar bytes
     * @throws IOException if the jar cannot be written
     */
    static InputStream jarWithEntry(Manifest manifest, String path, String text)
            throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            out.putNextEntry(new JarEntry(path));
            byte[] content = text.getBytes(StandardCharsets.UTF_8);
            out.write(content);
            out.closeEntry();
        }

        return new ByteArrayInputStream(bytes.toByteArray());
    }

    /**
     * Creates a jar with a manifest, text entries and the class files of classes.
     *
     * @param manifest the manifest of the jar
     * @param entries the text entries, from path to content in UTF-8
     * @param classes the classes whose class files go into the jar
     * @return a stream of the jar bytes
     * @throws IOException if a class file cannot be read
     */
    static InputStream jarWithEntries(
            Manifest manifest, Map<String, String> entries, Class<?>... classes)
            throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                out.putNextEntry(new JarEntry(entry.getKey()));
                byte[] content = entry.getValue().getBytes(StandardCharsets.UTF_8);
                out.write(content);
                out.closeEntry();
            }
            for (Class<?> type : classes) {
                String path = type.getName().replace('.', '/') + ".class";
                out.putNextEntry(new JarEntry(path));
                try (InputStream in =
                        TestBundles.class.getClassLoader().getResourceAsStream(path)) {
                    byte[] buffer = new byte[4096];
                    int count;
                    while ((count = in.read(buffer)) != -1) {
                        out.write(buffer, 0, count);
                    }
                }
                out.closeEntry();
            }
        }

        return new ByteArrayInputStream(bytes.toByteArray());
    }

    /**
     * Reads the content of a URL as UTF-8 text.
     *
     * @param url the URL to read
     * @return the text
     * @throws IOException if the URL cannot be read
     */
    static String read(URL url) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = url.openStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1) {
                bytes.write(buffer, 0, count);
            }
        }

        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    /**
     * Calls {@link PackageAdmin#refreshPackages(Bundle[])} and waits up to 30 seconds for the
     * {@code PACKAGES_REFRESHED} event.
     *
     * @param context the bundle context that gets the framework listener
     * @param packageAdmin the package admin service
     * @param bundles the bundles to refresh, or {@code null}
     * @return {@code true} if the event came in time
     * @throws InterruptedException if an interrupt stops the wait
     */
    static boolean refreshAndWait(
            BundleContext context, PackageAdmin packageAdmin, Bundle[] bundles)
            throws InterruptedException {
        CountDownLatch refreshed = new CountDownLatch(1);
        FrameworkListener listener =
                event -> {
                    if (event.getType() == FrameworkEvent.PACKAGES_REFRESHED) {
                        refreshed.countDown();
                    }
                };
        context.addFrameworkListener(listener);
        try {
            packageAdmin.refreshPackages(bundles);

            return refreshed.await(30, TimeUnit.SECONDS);
        } finally {
            context.removeFrameworkListener(listener);
        }
    }

    /**
     * Returns the package admin service of a bundle context.
     *
     * @param context the bundle context
     * @return the service
     */
    static PackageAdmin packageAdmin(BundleContext context) {
        ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());

        return (PackageAdmin) context.getService(reference);
    }

    /**
     * Starts a bundle and ignores a {@link BundleException}. The caller checks the state of the
     * bundle.
     *
     * @param bundle the bundle to start
     */
    static void startIgnoringFailure(Bundle bundle) {
        try {
            bundle.start();
        } catch (BundleException expected) {
            // The caller checks the state of the bundle.
        }
    }
}
