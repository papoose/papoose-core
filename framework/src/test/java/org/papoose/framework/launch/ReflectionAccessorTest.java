// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.newFramework;
import static org.papoose.framework.launch.TestBundles.stopAndWait;

import com.acme.fixture.activator.RecordingActivator;
import com.acme.fixture.reflection.ReflectionCaller;
import com.acme.fixture.reflection.ReflectionTarget;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameter;
import org.junit.runners.Parameterized.Parameters;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/**
 * Tests reflective calls on the classes of a bundle. The number of calls is sufficient for the JVM
 * to generate an accessor class. The tests run with different values of the {@code
 * org.osgi.framework.bootdelegation} property.
 */
@RunWith(Parameterized.class)
public class ReflectionAccessorTest {
    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    @Parameter public String bootDelegation;

    private Framework framework;
    private BundleContext context;

    @Parameters(name = "bootdelegation={0}")
    public static Object[] bootDelegations() {
        return new Object[] {null, "", "com.acme.boot.*"};
    }

    @Before
    public void setUp() throws Exception {
        Map<String, String> configuration = new HashMap<>();
        if (bootDelegation != null) {
            configuration.put(Constants.FRAMEWORK_BOOTDELEGATION, bootDelegation);
        }
        framework = newFramework(storage.getRoot(), configuration);
        framework.start();
        context = framework.getBundleContext();
    }

    @After
    public void tearDown() throws Exception {
        stopAndWait(framework);
    }

    @Test(timeout = 60000)
    public void bundleWithActivatorStartsManyTimes() throws Exception {
        Manifest manifest = manifest("cycles");
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Bundle-Activator", RecordingActivator.class.getName());
        attributes.putValue("Import-Package", "org.osgi.framework");
        InputStream bundleJar = jar(manifest, RecordingActivator.class);
        Bundle bundle = context.installBundle("test:cycles", bundleJar);

        for (int i = 0; i < ReflectionCaller.CALLS; i++) {
            bundle.start();
            assertEquals(Bundle.ACTIVE, bundle.getState());
            bundle.stop();
            assertEquals(Bundle.RESOLVED, bundle.getState());
        }
    }

    @Test(timeout = 60000)
    public void outsideCodeCallsConstructor() throws Exception {
        callFromOutside(ReflectionCaller.CONSTRUCTOR);
    }

    @Test(timeout = 60000)
    public void outsideCodeCallsInstanceMethod() throws Exception {
        callFromOutside(ReflectionCaller.INSTANCE_METHOD);
    }

    @Test(timeout = 60000)
    public void outsideCodeCallsStaticMethod() throws Exception {
        callFromOutside(ReflectionCaller.STATIC_METHOD);
    }

    @Test(timeout = 60000)
    public void outsideCodeDeserializesObject() throws Exception {
        callFromOutside(ReflectionCaller.DESERIALIZATION);
    }

    @Test(timeout = 60000)
    public void bundleCodeCallsConstructor() throws Exception {
        callFromBundle(ReflectionCaller.CONSTRUCTOR);
    }

    @Test(timeout = 60000)
    public void bundleCodeCallsInstanceMethod() throws Exception {
        callFromBundle(ReflectionCaller.INSTANCE_METHOD);
    }

    @Test(timeout = 60000)
    public void bundleCodeCallsStaticMethod() throws Exception {
        callFromBundle(ReflectionCaller.STATIC_METHOD);
    }

    @Test(timeout = 60000)
    public void bundleCodeDeserializesObject() throws Exception {
        callFromBundle(ReflectionCaller.DESERIALIZATION);
    }

    /**
     * Calls a member of a bundle class from code that no bundle loads.
     *
     * @param member the constant of {@link ReflectionCaller} that selects the member
     */
    private void callFromOutside(String member) throws Exception {
        Bundle bundle = installTarget();
        Class<?> target = bundle.loadClass(ReflectionTarget.class.getName());

        new ReflectionCaller().accept(member, target);
    }

    /**
     * Calls a member of a bundle class from code of the same bundle.
     *
     * @param member the constant of {@link ReflectionCaller} that selects the member
     */
    @SuppressWarnings("unchecked")
    private void callFromBundle(String member) throws Exception {
        Bundle bundle = installTarget();
        Class<?> target = bundle.loadClass(ReflectionTarget.class.getName());
        Class<?> callerClass = bundle.loadClass(ReflectionCaller.class.getName());
        assertSame(target.getClassLoader(), callerClass.getClassLoader());
        BiConsumer<String, Class<?>> caller =
                (BiConsumer<String, Class<?>>) callerClass.getConstructor().newInstance();

        caller.accept(member, target);
    }

    private Bundle installTarget() throws Exception {
        Class<?>[] nested = ReflectionCaller.class.getDeclaredClasses();
        InputStream bundleJar =
                jar(manifest("target"), ReflectionTarget.class, ReflectionCaller.class, nested[0]);

        return context.installBundle("test:target", bundleJar);
    }
}
