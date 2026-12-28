// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.activator.SystemStoppingActivator;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.startlevel.StartLevel;
import org.papoose.core.main.Main;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/**
 * Tests {@link Main}. {@link Main} exits its JVM. Each test runs {@link Main} in a new JVM and then
 * reads the start levels from the framework storage of that JVM.
 */
public class MainTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test(timeout = 120000)
    public void bundleStartLevelPropertySetsInitialBundleStartLevel() throws Exception {
        Properties configuration = new Properties();
        configuration.setProperty(Main.BUNDLE_START_LEVEL, "5");

        assertStartLevelsAfterMain(5, "papoose.auto.install", configuration);
    }

    @Test(timeout = 120000)
    public void initialBundleStartLevelIsOneWithoutBundleStartLevelProperty() throws Exception {
        assertStartLevelsAfterMain(1, "papoose.auto.install", new Properties());
    }

    @Test(timeout = 120000)
    public void bundleStartLevelPropertyBelowOneIsIgnored() throws Exception {
        Properties configuration = new Properties();
        configuration.setProperty(Main.BUNDLE_START_LEVEL, "0");

        assertStartLevelsAfterMain(1, "papoose.auto.install", configuration);
    }

    @Test(timeout = 120000)
    public void startLevelBelowOneInInstallKeyIsIgnored() throws Exception {
        assertStartLevelsAfterMain(1, "papoose.auto.install.0", new Properties());
    }

    /**
     * Runs {@link Main} with a bundle to install. This method then checks the initial bundle start
     * level and the start level of that bundle.
     *
     * @param expected the expected value of the two start levels
     * @param installKey the property key that installs the bundle
     * @param configuration the framework properties, which this method adds to
     * @throws Exception if {@link Main} or the framework fails
     */
    private void assertStartLevelsAfterMain(
            int expected, String installKey, Properties configuration) throws Exception {
        File storage = folder.newFolder("storage");
        String plainUrl = writeBundle("plain.jar", manifest("plain"));

        configuration.setProperty(Constants.FRAMEWORK_STORAGE, storage.getAbsolutePath());
        configuration.setProperty(installKey, plainUrl);
        addSystemStopper(configuration);

        runMain(configuration);

        Framework framework = TestBundles.startFrameworkWithServices(storage);
        try {
            BundleContext context = framework.getBundleContext();
            ServiceReference reference = context.getServiceReference(StartLevel.class.getName());
            StartLevel startLevel = (StartLevel) context.getService(reference);
            Bundle plain = findBundle(context, "plain");

            assertNotNull(plain);
            assertEquals(expected, startLevel.getInitialBundleStartLevel());
            assertEquals(expected, startLevel.getBundleStartLevel(plain));
        } finally {
            TestBundles.stopAndWait(framework);
        }
    }

    /**
     * Adds a bundle at start level 1 that stops the system bundle when it starts.
     *
     * @param configuration the framework properties to add to
     * @throws IOException if the bundle cannot be written
     */
    private void addSystemStopper(Properties configuration) throws IOException {
        Manifest manifest = manifest("stopper");
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Bundle-Activator", SystemStoppingActivator.class.getName());
        attributes.putValue("Import-Package", "org.osgi.framework");
        String url = writeBundle("stopper.jar", manifest, SystemStoppingActivator.class);

        configuration.setProperty("papoose.auto.start.1", url);
        configuration.setProperty(SystemStoppingActivator.STOP, "true");
    }

    private String writeBundle(String name, Manifest manifest, Class<?>... classes)
            throws IOException {
        Path path = folder.getRoot().toPath().resolve(name);
        try (InputStream in = jar(manifest, classes)) {
            Files.copy(in, path);
        }

        return path.toUri().toString();
    }

    private void runMain(Properties configuration) throws Exception {
        File file = folder.newFile("config.properties");
        try (OutputStream out = Files.newOutputStream(file.toPath())) {
            configuration.store(out, null);
        }

        File log = folder.newFile("main.log");
        String java = new File(System.getProperty("java.home"), "bin/java").getPath();
        Process process =
                new ProcessBuilder(
                                java,
                                "-cp",
                                System.getProperty("java.class.path"),
                                "-D" + Main.CONFIG_PROPERTIES_PROP + "=" + file.toURI(),
                                Main.class.getName())
                        .directory(folder.getRoot())
                        .redirectErrorStream(true)
                        .redirectOutput(log)
                        .start();
        try {
            boolean exited = process.waitFor(60, TimeUnit.SECONDS);
            byte[] bytes = Files.readAllBytes(log.toPath());
            String output = new String(bytes, StandardCharsets.UTF_8);

            assertTrue("Main did not exit: " + output, exited);
            assertEquals(output, 0, process.exitValue());
        } finally {
            process.destroyForcibly();
        }
    }

    private static Bundle findBundle(BundleContext context, String symbolicName) {
        for (Bundle bundle : context.getBundles()) {
            if (symbolicName.equals(bundle.getSymbolicName())) {
                return bundle;
            }
        }

        return null;
    }
}
