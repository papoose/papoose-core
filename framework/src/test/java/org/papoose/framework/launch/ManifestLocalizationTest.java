// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.papoose.framework.launch.TestBundles.jarWithEntries;
import static org.papoose.framework.launch.TestBundles.manifest;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.launch.Framework;

import java.io.InputStream;
import java.util.Dictionary;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/** Tests the search for the localization entries of the bundle headers. */
public class ManifestLocalizationTest {
    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Locale savedDefault;
    private Framework framework;
    private BundleContext context;

    @Before
    public void setUp() throws Exception {
        savedDefault = Locale.getDefault();
        Locale.setDefault(Locale.JAPAN);

        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();
    }

    @After
    public void tearDown() throws Exception {
        try {
            framework.stop();
            framework.waitForStop(0);
        } finally {
            Locale.setDefault(savedDefault);
        }
    }

    @Test(timeout = 60000)
    public void fragmentSearchUsesItsOwnLocalizationBaseName() throws Exception {
        Map<String, String> hostEntries = new LinkedHashMap<>();
        hostEntries.put("OSGI-INF/l10n/bundle_en.properties", "name=host\n");
        hostEntries.put("l10n/frag_en.properties", "name=fragment\n");
        Bundle host = installHost("test:host", "1.0.0", hostEntries);
        Bundle fragment = installFragment("test:fragment", new LinkedHashMap<String, String>());

        host.start();

        Dictionary<?, ?> headers = fragment.getHeaders("en");
        assertEquals("fragment", headers.get("X-Name"));
    }

    @Test(timeout = 60000)
    public void resolvedFragmentFindsEntryInHost() throws Exception {
        Map<String, String> fragmentEntries = new LinkedHashMap<>();
        fragmentEntries.put("l10n/frag_fr.properties", "name=fragment fr\n");
        Bundle fragment = installFragment("test:fragment", fragmentEntries);
        Map<String, String> hostEntries = new LinkedHashMap<>();
        hostEntries.put("l10n/frag_en.properties", "name=host en\n");
        Bundle host = installHost("test:host", "1.0.0", hostEntries);

        host.start();

        Dictionary<?, ?> headers = fragment.getHeaders("en");
        assertEquals("host en", headers.get("X-Name"));
    }

    @Test(timeout = 60000)
    public void resolvedFragmentFindsEntryInOtherFragmentOfHost() throws Exception {
        Bundle host = installHost("test:host", "1.0.0", new LinkedHashMap<String, String>());
        Bundle fragmentA = installFragment("test:fragment-a", new LinkedHashMap<String, String>());
        Map<String, String> fragmentBEntries = new LinkedHashMap<>();
        fragmentBEntries.put("l10n/frag_es.properties", "name=fragment b es\n");
        installFragment("test:fragment-b", fragmentBEntries);

        host.start();

        Dictionary<?, ?> headers = fragmentA.getHeaders("es");
        assertEquals("fragment b es", headers.get("X-Name"));
    }

    @Test(timeout = 60000)
    public void fragmentWithTwoHostsSearchesHostWithHighestVersion() throws Exception {
        Bundle fragment = installFragment("test:fragment", new LinkedHashMap<String, String>());
        Map<String, String> lowEntries = new LinkedHashMap<>();
        lowEntries.put("l10n/frag_en.properties", "name=host 1 en\n");
        lowEntries.put("l10n/frag_fr.properties", "name=host 1 fr\n");
        Bundle lowHost = installHost("test:host-1", "1.0.0", lowEntries);
        lowHost.start();
        Map<String, String> highEntries = new LinkedHashMap<>();
        highEntries.put("l10n/frag_en.properties", "name=host 2 en\n");
        Bundle highHost = installHost("test:host-2", "2.0.0", highEntries);

        highHost.start();

        Dictionary<?, ?> english = fragment.getHeaders("en");
        assertEquals("host 2 en", english.get("X-Name"));
        Dictionary<?, ?> french = fragment.getHeaders("fr");
        assertEquals("name", french.get("X-Name"));
    }

    @Test(timeout = 60000)
    public void hostFindsEntryInAttachedFragment() throws Exception {
        Map<String, String> hostEntries = new LinkedHashMap<>();
        hostEntries.put("OSGI-INF/l10n/bundle_en.properties", "name=host en\n");
        Bundle host = installHost("test:host", "1.0.0", hostEntries);
        Map<String, String> fragmentEntries = new LinkedHashMap<>();
        fragmentEntries.put("OSGI-INF/l10n/bundle_pt.properties", "name=fragment pt\n");
        fragmentEntries.put("OSGI-INF/l10n/bundle_en.properties", "name=fragment en\n");
        Manifest manifest = manifest("org.papoose.test.fragment");
        manifest.getMainAttributes().putValue("Fragment-Host", "h");
        InputStream jar = jarWithEntries(manifest, fragmentEntries);
        context.installBundle("test:fragment", jar);

        host.start();

        Dictionary<?, ?> portuguese = host.getHeaders("pt");
        assertEquals("fragment pt", portuguese.get("X-Name"));
        Dictionary<?, ?> english = host.getHeaders("en");
        assertEquals("host en", english.get("X-Name"));
    }

    @Test(timeout = 60000)
    public void variantLocaleFallsBackToCountryThenLanguageThenBase() throws Exception {
        Manifest manifest = manifest("org.papoose.test.variant");
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("X-A", "%a");
        attributes.putValue("X-B", "%b");
        attributes.putValue("X-C", "%c");
        attributes.putValue("X-D", "%d");
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("OSGI-INF/l10n/bundle_en_GB_welsh.properties", "a=welsh\n");
        entries.put("OSGI-INF/l10n/bundle_en_GB.properties", "a=en_GB\nb=en_GB\n");
        entries.put("OSGI-INF/l10n/bundle_en.properties", "a=en\nb=en\nc=en\n");
        entries.put("OSGI-INF/l10n/bundle.properties", "a=base\nb=base\nc=base\nd=base\n");
        InputStream jar = jarWithEntries(manifest, entries);
        Bundle bundle = context.installBundle("test:variant", jar);

        Dictionary<?, ?> headers = bundle.getHeaders("en_GB_welsh");

        assertEquals("welsh", headers.get("X-A"));
        assertEquals("en_GB", headers.get("X-B"));
        assertEquals("en", headers.get("X-C"));
        assertEquals("base", headers.get("X-D"));
    }

    @Test(timeout = 60000)
    public void uninstalledBundleGivesOnlyDefaultLocaleAndRawHeaders() throws Exception {
        Locale.setDefault(new Locale("pt", "BR"));
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("OSGI-INF/l10n/bundle_en.properties", "name=en\n");
        Bundle bundle = installNamedBundle("test:bundle", entries);

        bundle.uninstall();
        Locale.setDefault(Locale.US);

        Dictionary<?, ?> english = bundle.getHeaders("en");
        assertEquals("name", english.get("X-Name"));
        Dictionary<?, ?> raw = bundle.getHeaders("");
        assertEquals("%name", raw.get("X-Name"));
    }

    @Test(timeout = 60000)
    public void uninstalledBundleKeepsDefaultLocaleOfUninstallTime() throws Exception {
        Locale.setDefault(Locale.US);
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("OSGI-INF/l10n/bundle_en.properties", "name=en\n");
        entries.put("OSGI-INF/l10n/bundle_fr.properties", "name=fr\n");
        Bundle bundle = installNamedBundle("test:bundle", entries);

        bundle.uninstall();
        Locale.setDefault(Locale.FRANCE);

        Dictionary<?, ?> headers = bundle.getHeaders();
        assertEquals("en", headers.get("X-Name"));
        Dictionary<?, ?> nullLocaleHeaders = bundle.getHeaders(null);
        assertEquals("en", nullLocaleHeaders.get("X-Name"));
    }

    @Test(timeout = 60000)
    public void uninstallCompletesForMalformedLocalizationEntry() throws Exception {
        Locale.setDefault(Locale.US);
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("OSGI-INF/l10n/bundle_en.properties", "name=\\uZZZZ\n");
        Bundle bundle = installNamedBundle("test:bundle", entries);
        bundle.start();

        bundle.uninstall();

        assertEquals(Bundle.UNINSTALLED, bundle.getState());
        assertNull(context.getBundle(bundle.getBundleId()));
        Dictionary<?, ?> raw = bundle.getHeaders("");
        assertEquals("%name", raw.get("X-Name"));
    }

    @Test(timeout = 60000)
    public void malformedEntryInFragmentIsSkipped() throws Exception {
        Map<String, String> hostEntries = new LinkedHashMap<>();
        hostEntries.put("OSGI-INF/l10n/bundle.properties", "name=host base\n");
        Bundle host = installHost("test:host", "1.0.0", hostEntries);
        Map<String, String> fragmentEntries = new LinkedHashMap<>();
        fragmentEntries.put("OSGI-INF/l10n/bundle_pt.properties", "name=\\uZZZZ\n");
        fragmentEntries.put("l10n/frag_pt.properties", "name=\\uZZZZ\n");
        fragmentEntries.put("l10n/frag.properties", "name=fragment base\n");
        Bundle fragment = installFragment("test:fragment", fragmentEntries);

        host.start();

        Dictionary<?, ?> hostHeaders = host.getHeaders("pt");
        assertEquals("host base", hostHeaders.get("X-Name"));
        Dictionary<?, ?> fragmentHeaders = fragment.getHeaders("pt");
        assertEquals("fragment base", fragmentHeaders.get("X-Name"));
    }

    @Test(timeout = 60000)
    public void uninstallKeepsValidEntriesOfHostForMalformedEntryInFragment() throws Exception {
        Locale.setDefault(Locale.US);
        Map<String, String> hostEntries = new LinkedHashMap<>();
        hostEntries.put("OSGI-INF/l10n/bundle_en.properties", "name=host en\n");
        Bundle host = installHost("test:host", "1.0.0", hostEntries);
        Map<String, String> fragmentEntries = new LinkedHashMap<>();
        fragmentEntries.put("OSGI-INF/l10n/bundle_en_US.properties", "name=\\uZZZZ\n");
        installFragment("test:fragment", fragmentEntries);
        host.start();

        host.uninstall();

        Dictionary<?, ?> headers = host.getHeaders();
        assertEquals("host en", headers.get("X-Name"));
    }

    private Bundle installHost(String location, String version, Map<String, String> entries)
            throws Exception {
        Manifest manifest = manifest("h", version);
        manifest.getMainAttributes().putValue("X-Name", "%name");
        InputStream jar = jarWithEntries(manifest, entries);

        return context.installBundle(location, jar);
    }

    private Bundle installFragment(String location, Map<String, String> entries) throws Exception {
        String symbolicName = location.substring("test:".length());
        Manifest manifest = manifest(symbolicName);
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Fragment-Host", "h");
        attributes.putValue("Bundle-Localization", "l10n/frag");
        attributes.putValue("X-Name", "%name");
        InputStream jar = jarWithEntries(manifest, entries);

        return context.installBundle(location, jar);
    }

    private Bundle installNamedBundle(String location, Map<String, String> entries)
            throws Exception {
        Manifest manifest = manifest("org.papoose.test.named");
        manifest.getMainAttributes().putValue("X-Name", "%name");
        InputStream jar = jarWithEntries(manifest, entries);

        return context.installBundle(location, jar);
    }
}
