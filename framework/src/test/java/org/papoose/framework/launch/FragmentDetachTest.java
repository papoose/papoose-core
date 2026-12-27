// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.jarWithEntry;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.packageAdmin;
import static org.papoose.framework.launch.TestBundles.read;
import static org.papoose.framework.launch.TestBundles.refreshAndWait;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.BundleException;
import org.osgi.framework.SynchronousBundleListener;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;

import java.io.InputStream;
import java.net.URL;
import java.util.Arrays;
import java.util.List;
import java.util.jar.Manifest;

/** Tests the detachment of fragments from their hosts. */
public class FragmentDetachTest {
    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Framework framework;
    private BundleContext context;
    private PackageAdmin packageAdmin;

    @Before
    public void setUp() throws Exception {
        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();
        packageAdmin = packageAdmin(context);
    }

    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 60000)
    public void uninstalledFragmentStaysAttachedUntilHostIsRefreshed() throws Exception {
        Bundle fragment = installFragment("f", "r.txt", "text");
        Bundle host = installHost();
        host.start();
        assertEquals(Bundle.RESOLVED, fragment.getState());

        fragment.uninstall();

        assertEquals(Bundle.UNINSTALLED, fragment.getState());
        URL resource = host.getResource("r.txt");
        assertNotNull(resource);
        assertEquals("text", read(resource));
        assertArrayEquals(new Bundle[] {fragment}, packageAdmin.getFragments(host));

        assertTrue(refreshAndWait(context, packageAdmin, new Bundle[] {host}));

        assertNull(host.getResource("r.txt"));
        assertNull(packageAdmin.getFragments(host));
    }

    @Test(timeout = 60000)
    public void uninstallOfHostDetachesFragment() throws Exception {
        Bundle fragment = installFragment("f", "r.txt", "text");
        Bundle host = installHost();
        host.start();
        assertEquals(Bundle.RESOLVED, fragment.getState());
        BundleEventLog log = BundleEventLog.record(context);

        host.uninstall();

        assertEquals(Bundle.INSTALLED, fragment.getState());
        assertNull(packageAdmin.getHosts(fragment));
        List<String> events = log.get();
        assertTrue(events.toString(), events.contains("UNRESOLVED f"));
    }

    @Test(timeout = 60000)
    public void refreshOfHostDetachesAndAttachesFragmentAgain() throws Exception {
        Bundle fragment = installFragment("f", "r.txt", "text");
        Bundle host = installHost();
        host.start();
        BundleEventLog log = BundleEventLog.record(context);

        assertTrue(refreshAndWait(context, packageAdmin, new Bundle[] {host}));

        List<String> events = log.get();
        int unresolved = events.indexOf("UNRESOLVED f");
        int resolved = events.lastIndexOf("RESOLVED f");
        assertTrue(events.toString(), unresolved >= 0);
        assertTrue(events.toString(), resolved > unresolved);
        assertEquals(Bundle.RESOLVED, fragment.getState());
        assertArrayEquals(new Bundle[] {host}, packageAdmin.getHosts(fragment));
    }

    @Test(timeout = 60000)
    public void uninstallOfAttachedFragmentFiresUnresolved() throws Exception {
        Bundle fragment = installFragment("f", "r.txt", "text");
        Bundle host = installHost();
        host.start();
        assertEquals(Bundle.RESOLVED, fragment.getState());
        BundleEventLog log = BundleEventLog.record(context);

        fragment.uninstall();

        assertEquals(Arrays.asList("UNRESOLVED f", "UNINSTALLED f"), log.get());
        assertEquals(Bundle.UNINSTALLED, fragment.getState());
    }

    @Test(timeout = 60000)
    public void refreshOfUninstalledFragmentDetachesItFromHost() throws Exception {
        Bundle fragment = installFragment("f", "r.txt", "text");
        Bundle host = installHost();
        host.start();
        fragment.uninstall();
        BundleEventLog log = BundleEventLog.record(context);

        assertTrue(refreshAndWait(context, packageAdmin, new Bundle[] {fragment}));

        assertEquals(Bundle.ACTIVE, host.getState());
        assertNull(packageAdmin.getFragments(host));
        assertNull(host.getResource("r.txt"));
        List<String> events = log.get();
        assertTrue(events.toString(), events.contains("UNRESOLVED h"));
    }

    @Test(timeout = 60000)
    public void refreshOfFragmentResolvesInactiveHostAgain() throws Exception {
        Bundle first = installFragment("f1", "one.txt", "one");
        installFragment("f2", "two.txt", "two");
        Bundle host = installHost();
        assertTrue(packageAdmin.resolveBundles(new Bundle[] {host}));
        first.uninstall();
        BundleEventLog log = BundleEventLog.record(context);

        assertTrue(refreshAndWait(context, packageAdmin, new Bundle[] {first}));

        assertEquals(Bundle.RESOLVED, host.getState());
        List<String> events = log.get();
        assertTrue(events.toString(), events.contains("RESOLVED h"));
    }

    @Test(timeout = 60000)
    public void refreshOfExporterLeavesInactiveHostUnresolved() throws Exception {
        Manifest exporterManifest = manifest("e");
        exporterManifest.getMainAttributes().putValue("Export-Package", "p");
        InputStream exporterJar = jar(exporterManifest);
        Bundle exporter = context.installBundle("test:e", exporterJar);
        Bundle fragment = installFragment("f", "r.txt", "text");
        Manifest hostManifest = manifest("h");
        hostManifest.getMainAttributes().putValue("Import-Package", "p");
        InputStream hostJar = jar(hostManifest);
        Bundle host = context.installBundle("test:h", hostJar);
        assertTrue(packageAdmin.resolveBundles(new Bundle[] {host}));
        assertEquals(Bundle.RESOLVED, fragment.getState());

        assertTrue(refreshAndWait(context, packageAdmin, new Bundle[] {exporter}));

        assertEquals(Bundle.INSTALLED, host.getState());
        assertEquals(Bundle.INSTALLED, fragment.getState());
    }

    @Test(timeout = 60000)
    public void refreshOfFragmentAttachesRemainingFragmentsAgain() throws Exception {
        Bundle first = installFragment("f1", "one.txt", "one");
        Bundle second = installFragment("f2", "two.txt", "two");
        Bundle host = installHost();
        assertTrue(packageAdmin.resolveBundles(new Bundle[] {host}));
        first.uninstall();

        assertTrue(refreshAndWait(context, packageAdmin, new Bundle[] {first}));

        assertArrayEquals(new Bundle[] {second}, packageAdmin.getFragments(host));
        assertEquals(Bundle.RESOLVED, second.getState());
        assertNotNull(host.getResource("two.txt"));
        assertNull(host.getResource("one.txt"));
    }

    @Test(timeout = 60000)
    public void refreshOfHostRemovesOldGenerationOfUpdatedFragment() throws Exception {
        Bundle fragment = installFragment("f", "old.txt", "old");
        Bundle host = installHost();
        host.start();
        fragment.update(fragmentJar("f", "new.txt", "new"));

        assertTrue(refreshAndWait(context, packageAdmin, new Bundle[] {host}));

        assertArrayEquals(new Bundle[] {fragment}, packageAdmin.getFragments(host));
        assertEquals(Bundle.RESOLVED, fragment.getState());
        assertNotNull(host.getResource("new.txt"));
        assertNull(host.getResource("old.txt"));
        BundleEventLog log = BundleEventLog.record(context);

        assertTrue(refreshAndWait(context, packageAdmin, null));

        assertFalse(log.get().toString(), log.get().contains("STOPPED h"));
    }

    @Test(timeout = 60000)
    public void updateOfHostFiresUnresolvedForDetachedFragment() throws Exception {
        Bundle fragment = installFragment("f", "r.txt", "text");
        Bundle host = installHost();
        assertTrue(packageAdmin.resolveBundles(new Bundle[] {host}));
        assertEquals(Bundle.RESOLVED, fragment.getState());
        BundleEventLog log = BundleEventLog.record(context);

        InputStream hostJar = jar(manifest("h"));
        host.update(hostJar);

        assertEquals(Bundle.INSTALLED, fragment.getState());
        List<String> events = log.get();
        assertTrue(events.toString(), events.contains("UNRESOLVED f"));
    }

    @Test(timeout = 60000)
    public void refreshFiresNoUnresolvedForFragmentOfHostThatStaysActive() throws Exception {
        Bundle fragment = installFragment("f", "r.txt", "text");
        Bundle host = installHost();
        host.start();
        BundleEventLog log = BundleEventLog.record(context);
        SynchronousBundleListener restarter =
                event -> {
                    if (event.getBundle() == host && event.getType() == BundleEvent.STOPPED) {
                        startHost(host);
                    }
                };
        context.addBundleListener(restarter);

        assertTrue(refreshAndWait(context, packageAdmin, new Bundle[] {host}));

        context.removeBundleListener(restarter);
        assertEquals(Bundle.ACTIVE, host.getState());
        assertEquals(Bundle.RESOLVED, fragment.getState());
        List<String> events = log.get();
        assertFalse(events.toString(), events.contains("UNRESOLVED f"));
    }

    private static void startHost(Bundle host) {
        try {
            host.start(Bundle.START_TRANSIENT);
        } catch (BundleException be) {
            throw new IllegalStateException(be);
        }
    }

    private Bundle installHost() throws Exception {
        InputStream hostJar = jar(manifest("h"));

        return context.installBundle("test:h", hostJar);
    }

    private Bundle installFragment(String symbolicName, String path, String text) throws Exception {
        InputStream fragmentJar = fragmentJar(symbolicName, path, text);

        return context.installBundle("test:" + symbolicName, fragmentJar);
    }

    private static InputStream fragmentJar(String symbolicName, String path, String text)
            throws Exception {
        Manifest manifest = manifest(symbolicName);
        manifest.getMainAttributes().putValue("Fragment-Host", "h");

        return jarWithEntry(manifest, path, text);
    }
}
