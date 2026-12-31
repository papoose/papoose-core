// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.newFramework;
import static org.papoose.framework.launch.TestBundles.servicesConfiguration;
import static org.papoose.framework.launch.TestBundles.stopAndWait;

import com.acme.fixture.permission.CallRunner;
import com.acme.fixture.reflection.ReflectionCaller;
import com.acme.fixture.reflection.ReflectionTarget;

import org.junit.After;
import org.junit.Before;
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
import org.papoose.core.BundleClassLoader;
import org.papoose.core.PapooseConstants;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.AllPermission;
import java.security.CodeSource;
import java.security.Permission;
import java.security.PermissionCollection;
import java.security.Permissions;
import java.security.Policy;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/** Tests the access of a bundle to the reflection packages of the JVM. */
public class ReflectionPackageTest {
    private static final String VERSION = System.getProperty("java.specification.version");
    private static final String JAVA_8_PACKAGE = "sun.reflect";
    private static final String JAVA_9_PACKAGE = "jdk.internal.reflect";
    private static final String[] REFLECTION_PACKAGES = {JAVA_8_PACKAGE, JAVA_9_PACKAGE};
    private static final String[] PARENTS = {
        Constants.FRAMEWORK_BUNDLE_PARENT_BOOT,
        Constants.FRAMEWORK_BUNDLE_PARENT_APP,
        Constants.FRAMEWORK_BUNDLE_PARENT_FRAMEWORK
    };
    private static final String ACCESSOR = ".MethodAccessorImpl";
    private static final String SUBCLASS = "com.acme.accessor.AccessorSubclass";
    private static final PermissionInfo[] BUNDLE_PERMISSIONS = {
        new PermissionInfo(PackagePermission.class.getName(), "*", "import,exportonly")
    };

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Policy savedPolicy;
    private Framework framework;
    private BundleContext context;

    @Before
    public void setUp() {
        savedPolicy = Policy.getPolicy();
    }

    @After
    public void tearDown() throws Exception {
        try {
            if (framework != null) {
                stopAndWait(framework);
            }
        } finally {
            if (System.getSecurityManager() != null) {
                System.setSecurityManager(null);
            }
            Policy.setPolicy(savedPolicy);
        }
    }

    @Test(timeout = 60000)
    public void bundleLoadsItsPrivateAccessorClass() throws Exception {
        launch(new HashMap<>());

        for (String packageName : REFLECTION_PACKAGES) {
            String className = packageName + ACCESSOR;
            InputStream bundleJar = compiledJar(manifest("private." + packageName), className);
            Bundle bundle = context.installBundle("test:private." + packageName, bundleJar);

            Class<?> loaded = bundle.loadClass(className);

            Class<?> marker = bundle.loadClass(ReflectionTarget.class.getName());
            assertSame(marker.getClassLoader(), loaded.getClassLoader());
        }
    }

    @Test(timeout = 60000)
    public void bundleLoadsImportedAccessorClass() throws Exception {
        launch(new HashMap<>());

        for (String packageName : REFLECTION_PACKAGES) {
            String className = packageName + ACCESSOR;
            Manifest exporterManifest = manifest("exporter." + packageName);
            exporterManifest.getMainAttributes().putValue("Export-Package", packageName);
            InputStream exporterJar = compiledJar(exporterManifest, className);
            Bundle exporter = context.installBundle("test:exporter." + packageName, exporterJar);
            Bundle importer = installImporter(packageName);

            assertSame(exporter.loadClass(className), importer.loadClass(className));
        }
    }

    @Test(timeout = 60000)
    public void reflectiveCallSucceedsWhenImportedPackageHasNoAccessorClass() throws Exception {
        launch(new HashMap<>());

        for (String packageName : REFLECTION_PACKAGES) {
            Manifest exporterManifest = manifest("exporter." + packageName);
            exporterManifest.getMainAttributes().putValue("Export-Package", packageName);
            context.installBundle("test:exporter." + packageName, jar(exporterManifest));
            Bundle importer = installImporter(packageName);
            Class<?> target = importer.loadClass(ReflectionTarget.class.getName());

            new ReflectionCaller().accept(ReflectionCaller.INSTANCE_METHOD, target);
        }
    }

    @Test(timeout = 60000)
    public void reflectiveCallSucceedsAfterUpdateOfBundle() throws Exception {
        launch(new HashMap<>());
        InputStream bundleJar = jar(manifest("updated"), ReflectionTarget.class);
        Bundle bundle = context.installBundle("test:updated", bundleJar);
        Class<?> target = bundle.loadClass(ReflectionTarget.class.getName());

        InputStream update = jar(manifest("updated", "2.0.0"), ReflectionTarget.class);
        bundle.update(update);

        new ReflectionCaller().accept(ReflectionCaller.INSTANCE_METHOD, target);
    }

    @Test(timeout = 60000)
    public void reflectiveCallSucceedsAfterUninstallOfBundleWithDynamicImport() throws Exception {
        launch(new HashMap<>());
        Manifest manifest = manifest("uninstalled");
        manifest.getMainAttributes().putValue("DynamicImport-Package", "*");
        InputStream bundleJar = jar(manifest, ReflectionTarget.class);
        Bundle bundle = context.installBundle("test:uninstalled", bundleJar);
        Class<?> target = bundle.loadClass(ReflectionTarget.class.getName());

        bundle.uninstall();

        new ReflectionCaller().accept(ReflectionCaller.INSTANCE_METHOD, target);
    }

    @Test(timeout = 60000)
    public void reflectiveCallSucceedsAfterStopOfFramework() throws Exception {
        launch(new HashMap<>());
        String packageName = vmPackage();
        Manifest exporterManifest = manifest("exporter");
        exporterManifest.getMainAttributes().putValue("Export-Package", packageName);
        context.installBundle("test:exporter", jar(exporterManifest));
        Bundle importer = installImporter(packageName);
        Class<?> target = importer.loadClass(ReflectionTarget.class.getName());

        stopAndWait(framework);

        new ReflectionCaller().accept(ReflectionCaller.INSTANCE_METHOD, target);
    }

    @Test(timeout = 60000)
    public void loadedAccessorSuperclassStartsNoDynamicImport() throws Exception {
        launch(new HashMap<>());
        String packageName = vmPackage();
        String superclassName = packageName + ".MethodAccessorImpl";
        Manifest importerManifest = manifest("importer.dynamic");
        importerManifest.getMainAttributes().putValue("DynamicImport-Package", "*");
        InputStream importerJar = jar(importerManifest, ReflectionTarget.class);
        Bundle importer = context.installBundle("test:importer.dynamic", importerJar);
        Class<?> target = importer.loadClass(ReflectionTarget.class.getName());
        BundleClassLoader classLoader = (BundleClassLoader) target.getClassLoader();
        // The JVM records the bundle class loader as an initiating loader of the class.
        Class<?> superclass = Class.forName(superclassName, false, classLoader);

        Manifest exporterManifest = manifest("exporter");
        exporterManifest.getMainAttributes().putValue("Export-Package", packageName);
        Bundle exporter = context.installBundle("test:exporter", jar(exporterManifest));
        exporter.start();

        assertSame(superclass, classLoader.loadClass(superclassName));
        assertTrue(classLoader.getWires().isEmpty());
    }

    @Test(timeout = 60000)
    public void bundleDoesNotFindOtherReflectionClasses() throws Exception {
        launch(new HashMap<>());
        InputStream bundleJar = jar(manifest("other"), ReflectionTarget.class);
        Bundle bundle = context.installBundle("test:other", bundleJar);

        for (String packageName : REFLECTION_PACKAGES) {
            assertNotFound(bundle, packageName + ".ReflectionFactory");
            assertNotFound(bundle, packageName + ".MagicAccessorImpl");
        }
    }

    @Test(timeout = 60000)
    public void restrictedBundleCallsMembersByReflection() throws Exception {
        for (String parent : PARENTS) {
            callAsRestrictedBundle(parent, null);
        }
    }

    @Test(timeout = 60000)
    public void restrictedBundleCallsMembersWhenReflectionPackagesAreDelegated() throws Exception {
        for (String parent : PARENTS) {
            callAsRestrictedBundle(parent, JAVA_8_PACKAGE + "," + JAVA_9_PACKAGE);
        }
    }

    @Test(timeout = 60000)
    public void restrictedBundleCannotExtendAccessorClass() throws Exception {
        for (String parent : PARENTS) {
            launchWithSecurity(parent, null);
            Bundle bundle = installRestricted(parent, SUBCLASS);
            Class<?> target = bundle.loadClass(ReflectionTarget.class.getName());
            caller(bundle).accept(ReflectionCaller.INSTANCE_METHOD, target);

            try {
                bundle.loadClass(SUBCLASS);
                fail("The security manager must refuse the access to the package");
            } catch (SecurityException expected) {
                assertEquals(Bundle.RESOLVED, bundle.getState());
            }

            stopAndWait(framework);
        }
    }

    @Test(timeout = 60000)
    public void restrictedBundleLoadsItsPrivateAccessorClass() throws Exception {
        Thread thread = Thread.currentThread();
        ClassLoader contextClassLoader = thread.getContextClassLoader();
        String className = vmPackage() + ACCESSOR;

        // The framework class loader is not an ancestor of the bundle class loaders.
        thread.setContextClassLoader(new OsgiApiClassLoader());
        try {
            launchWithSecurity(Constants.FRAMEWORK_BUNDLE_PARENT_BOOT, null);
        } finally {
            thread.setContextClassLoader(contextClassLoader);
        }
        Bundle bundle = installRestricted("private", CallRunner.class.getName(), className);
        Function<Callable<?>, Exception> runner = runner(bundle);
        ClassLoader loader = runner.getClass().getClassLoader();

        Exception exception = runner.apply(() -> loader.loadClass(className));

        assertNull(exception);
        assertSame(loader, loader.loadClass(className).getClassLoader());
    }

    @Test(timeout = 60000)
    public void restrictedBundleDoesNotFindAccessorClass() throws Exception {
        for (String parent : PARENTS) {
            launchWithSecurity(parent, null);
            Bundle bundle = installRestricted(parent, CallRunner.class.getName());
            Function<Callable<?>, Exception> runner = runner(bundle);

            assertAccessorsNotFound(runner);

            Class<?> target = bundle.loadClass(ReflectionTarget.class.getName());
            caller(bundle).accept(ReflectionCaller.INSTANCE_METHOD, target);

            assertAccessorsNotFound(runner);

            stopAndWait(framework);
        }
    }

    private void callAsRestrictedBundle(String parent, String bootDelegation) throws Exception {
        launchWithSecurity(parent, bootDelegation);
        Bundle bundle = installRestricted(parent);
        Class<?> target = bundle.loadClass(ReflectionTarget.class.getName());
        BiConsumer<String, Class<?>> caller = caller(bundle);

        caller.accept(ReflectionCaller.CONSTRUCTOR, target);
        caller.accept(ReflectionCaller.INSTANCE_METHOD, target);
        caller.accept(ReflectionCaller.STATIC_METHOD, target);
        caller.accept(ReflectionCaller.DESERIALIZATION, target);

        stopAndWait(framework);
    }

    private void launch(Map<String, String> configuration) throws Exception {
        framework = newFramework(storage.newFolder(), configuration);
        framework.start();
        context = framework.getBundleContext();
    }

    private void launchWithSecurity(String parent, String bootDelegation) throws Exception {
        assumeTrue(isJava8() || Integer.parseInt(VERSION) < 18);

        Policy.setPolicy(new AllPermissionPolicy());
        Map<String, String> configuration = servicesConfiguration();
        configuration.put(Constants.FRAMEWORK_SECURITY, Constants.FRAMEWORK_SECURITY_OSGI);
        configuration.put(Constants.FRAMEWORK_BUNDLE_PARENT, parent);
        if (bootDelegation != null) {
            configuration.put(Constants.FRAMEWORK_BOOTDELEGATION, bootDelegation);
        }
        configuration.put(PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES, "permission-admin");
        configuration.put("permission-admin", "org.papoose.core.PermissionAdminImpl");
        launch(configuration);
    }

    /**
     * Installs a bundle that has only {@link #BUNDLE_PERMISSIONS}.
     *
     * @param name the symbolic name of the bundle
     * @param compiled the names of the compiled classes that the bundle has
     * @return the bundle
     */
    private Bundle installRestricted(String name, String... compiled) throws Exception {
        String location = "test:" + name;
        ServiceReference reference = context.getServiceReference(PermissionAdmin.class.getName());
        PermissionAdmin permissionAdmin = (PermissionAdmin) context.getService(reference);
        permissionAdmin.setPermissions(location, BUNDLE_PERMISSIONS);
        InputStream bundleJar = compiledJar(manifest(name), compiled);

        return context.installBundle(location, bundleJar);
    }

    private Bundle installImporter(String packageName) throws Exception {
        Manifest manifest = manifest("importer." + packageName);
        manifest.getMainAttributes().putValue("Import-Package", packageName);
        InputStream bundleJar = jar(manifest, ReflectionTarget.class);

        return context.installBundle("test:importer." + packageName, bundleJar);
    }

    @SuppressWarnings("unchecked")
    private static BiConsumer<String, Class<?>> caller(Bundle bundle) throws Exception {
        Class<?> callerClass = bundle.loadClass(ReflectionCaller.class.getName());
        assertNotSame(ReflectionCaller.class, callerClass);

        return (BiConsumer<String, Class<?>>) callerClass.getConstructor().newInstance();
    }

    @SuppressWarnings("unchecked")
    private static Function<Callable<?>, Exception> runner(Bundle bundle) throws Exception {
        Class<?> runnerClass = bundle.loadClass(CallRunner.class.getName());

        return (Function<Callable<?>, Exception>) runnerClass.getConstructor().newInstance();
    }

    /**
     * Loads the accessor class of each reflection package with the permissions of a bundle, and
     * makes sure that the class loader of the bundle does not find it.
     *
     * @param runner the runner that the bundle loaded
     */
    private static void assertAccessorsNotFound(Function<Callable<?>, Exception> runner) {
        ClassLoader loader = runner.getClass().getClassLoader();
        for (String packageName : REFLECTION_PACKAGES) {
            String className = packageName + ACCESSOR;

            Exception exception = runner.apply(() -> loader.loadClass(className));

            assertTrue(exception instanceof ClassNotFoundException);
        }
    }

    private static void assertNotFound(Bundle bundle, String className) {
        try {
            bundle.loadClass(className);
            fail("The bundle must not find " + className);
        } catch (ClassNotFoundException expected) {
            assertEquals(Bundle.RESOLVED, bundle.getState());
        }
    }

    /**
     * Creates a jar with a manifest, the fixture classes for reflection and compiled classes.
     *
     * @param manifest the manifest of the jar
     * @param classNames the names of the compiled classes that go into the jar
     * @return a stream of the jar bytes
     */
    private InputStream compiledJar(Manifest manifest, String... classNames) throws Exception {
        List<String> names =
                new ArrayList<>(
                        Arrays.asList(
                                ReflectionTarget.class.getName(),
                                ReflectionCaller.class.getName(),
                                ReflectionCaller.class.getName() + "$TargetInputStream"));
        names.addAll(Arrays.asList(classNames));
        File compiled = compileAccessors();

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            for (String name : names) {
                String path = name.replace('.', '/') + ".class";
                File classFile = new File(compiled, path);
                if (!classFile.exists()) {
                    ClassLoader loader = ReflectionPackageTest.class.getClassLoader();
                    classFile = new File(loader.getResource(path).toURI());
                }
                byte[] content = Files.readAllBytes(classFile.toPath());
                out.putNextEntry(new JarEntry(path));
                out.write(content);
                out.closeEntry();
            }
        }

        return new ByteArrayInputStream(bytes.toByteArray());
    }

    /**
     * Compiles a public {@code MethodAccessorImpl} class in each reflection package. Then this
     * method compiles {@link #SUBCLASS}, which extends the class of the running JVM version.
     *
     * @return the directory of the class files
     */
    private File compileAccessors() throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assumeNotNull(compiler);

        File sources = storage.newFolder();
        List<String> arguments = new ArrayList<>();
        if (!isJava8()) {
            arguments.addAll(Arrays.asList("--release", "8"));
        }
        for (String packageName : REFLECTION_PACKAGES) {
            String text = "package " + packageName + "; public class MethodAccessorImpl {}";
            arguments.add(writeSource(sources, packageName + ACCESSOR, text));
        }
        String text =
                "package com.acme.accessor; public class AccessorSubclass extends "
                        + vmPackage()
                        + ACCESSOR
                        + " {}";
        arguments.add(writeSource(sources, SUBCLASS, text));

        int result = compiler.run(null, null, null, arguments.toArray(new String[0]));
        assertEquals(0, result);

        return sources;
    }

    private static boolean isJava8() {
        return VERSION.startsWith("1.");
    }

    private static String vmPackage() {
        return isJava8() ? JAVA_8_PACKAGE : JAVA_9_PACKAGE;
    }

    private static String writeSource(File directory, String className, String text)
            throws Exception {
        File source = new File(directory, className.replace('.', '/') + ".java");
        File packageDirectory = source.getParentFile();
        assertTrue(packageDirectory.mkdirs());
        Files.write(source.toPath(), text.getBytes(StandardCharsets.UTF_8));

        return source.getAbsolutePath();
    }

    /** A class loader that has only the classes of the JVM and of the OSGi API. */
    private static final class OsgiApiClassLoader extends ClassLoader {
        OsgiApiClassLoader() {
            super(ClassLoader.getSystemClassLoader().getParent());
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            if (!name.startsWith("org.osgi.")) {
                throw new ClassNotFoundException(name);
            }

            return Bundle.class.getClassLoader().loadClass(name);
        }
    }

    /** A policy that grants all permissions to all code. */
    private static final class AllPermissionPolicy extends Policy {
        @Override
        public PermissionCollection getPermissions(CodeSource codeSource) {
            Permissions permissions = new Permissions();
            permissions.add(new AllPermission());

            return permissions;
        }

        @Override
        public boolean implies(ProtectionDomain domain, Permission permission) {
            return true;
        }
    }
}
