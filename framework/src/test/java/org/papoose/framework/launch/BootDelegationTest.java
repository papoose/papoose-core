// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNotNull;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.newFramework;
import static org.papoose.framework.launch.TestBundles.stopAndWait;

import com.acme.fixture.Marker;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import javax.security.auth.x500.X500Principal;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/** Tests the {@code org.osgi.framework.bootdelegation} property. */
public class BootDelegationTest {
    private static final String VM_CLASS = X500Principal.class.getName();

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    @Test(timeout = 60000)
    public void singleWildcardDelegatesEachPackageToParent() throws Exception {
        assertSame(Marker.class, loadMarker("*"));
        assertNotSame(Marker.class, loadMarker(null));
        assertNotSame(Marker.class, loadMarker("junk.*"));
    }

    @Test(timeout = 60000)
    public void wildcardEntryMatchesOnlySubpackages() throws Exception {
        assertSame(Marker.class, loadMarker("com.acme.*"));
        assertNotSame(Marker.class, loadMarker("com.acme.fixture.*"));
        assertNotSame(Marker.class, loadMarker("com.acme.fix.*"));
    }

    @Test(timeout = 60000)
    public void bundleLoadsItsOwnCopyOfVmPackageWhenNotDelegated() throws Exception {
        byte[] copy = compileVmClassCopy();

        Class<?> own = loadVmClass(copy, null);
        assertNotSame(X500Principal.class, own);
        assertNotNull(own.getClassLoader());

        String[] delegations = {
            "javax.security.auth.x500", "javax.security.auth.*", "javax.security.*"
        };
        for (String delegation : delegations) {
            assertSame(X500Principal.class, loadVmClass(copy, delegation));
        }
    }

    private Class<?> loadMarker(String bootDelegation) throws Exception {
        Framework framework = launch(Constants.FRAMEWORK_BUNDLE_PARENT_FRAMEWORK, bootDelegation);
        try {
            Manifest manifest = manifest("private-marker");
            InputStream bundleJar = jar(manifest, Marker.class);
            Bundle bundle =
                    framework.getBundleContext().installBundle("test:private-marker", bundleJar);

            return bundle.loadClass(Marker.class.getName());
        } finally {
            stopAndWait(framework);
        }
    }

    private Class<?> loadVmClass(byte[] copy, String bootDelegation) throws Exception {
        Framework framework = launch(null, bootDelegation);
        try {
            Manifest manifest = manifest("vm-copy");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
                out.putNextEntry(new JarEntry(VM_CLASS.replace('.', '/') + ".class"));
                out.write(copy);
                out.closeEntry();
            }
            InputStream bundleJar = new ByteArrayInputStream(bytes.toByteArray());
            Bundle bundle = framework.getBundleContext().installBundle("test:vm-copy", bundleJar);

            return bundle.loadClass(VM_CLASS);
        } finally {
            stopAndWait(framework);
        }
    }

    private Framework launch(String parent, String bootDelegation) throws Exception {
        Map<String, String> configuration = new HashMap<>();
        if (parent != null) {
            configuration.put(Constants.FRAMEWORK_BUNDLE_PARENT, parent);
        }
        if (bootDelegation != null) {
            configuration.put(Constants.FRAMEWORK_BOOTDELEGATION, bootDelegation);
        }
        Framework framework = newFramework(storage.newFolder(), configuration);
        framework.init();
        framework.start();

        return framework;
    }

    private byte[] compileVmClassCopy() throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assumeNotNull(compiler);

        File sources = storage.newFolder("src");
        File packageDirectory = new File(sources, "javax/security/auth/x500");
        assertTrue(packageDirectory.mkdirs());
        File source = new File(packageDirectory, "X500Principal.java");
        String text = "package javax.security.auth.x500;\npublic class X500Principal {}\n";
        Files.write(source.toPath(), text.getBytes(StandardCharsets.UTF_8));

        List<String> arguments = new ArrayList<>();
        String specification = System.getProperty("java.specification.version");
        if (!specification.startsWith("1.")) {
            arguments.add("--release");
            arguments.add("8");
        }
        arguments.add(source.getAbsolutePath());
        int result = compiler.run(null, null, null, arguments.toArray(new String[0]));
        assertEquals(0, result);

        File classFile = new File(packageDirectory, "X500Principal.class");

        return Files.readAllBytes(classFile.toPath());
    }
}
