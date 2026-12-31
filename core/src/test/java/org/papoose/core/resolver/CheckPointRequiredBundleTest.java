// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.resolver;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.BundleException;
import org.papoose.core.BundleClassLoader;
import org.papoose.core.BundleController;
import org.papoose.core.BundleGeneration;
import org.papoose.core.Papoose;
import org.papoose.core.Wire;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.descriptions.ImportDescription;
import org.papoose.core.mock.MockArchiveStore;
import org.papoose.core.mock.MockBundleStore;
import org.papoose.core.mock.MockStore;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Tests the check point of a dynamic import while a refresh removes a required bundle. */
public class CheckPointRequiredBundleTest {
    private static final String PACKAGE = "com.acme";

    private ExecutorService executorService;
    private Papoose framework;
    private BundleGeneration required;
    private BundleGeneration importer;
    private ImportDescription dynamicImport;

    @Before
    public void setUp() throws Exception {
        executorService =
                new ThreadPoolExecutor(1, 1, 60, TimeUnit.SECONDS, new PriorityBlockingQueue<>());
        framework = new Papoose(new MockStore(), executorService, new Properties());

        required = generation(1);
        importer = generation(2);

        ExportDescription export =
                new ExportDescription(Collections.singleton(PACKAGE), Collections.emptyMap());
        Wire requiredWire = new Wire(PACKAGE, export, required);
        BundleClassLoader classLoader = classLoader(importer, requiredWire);
        importer.setClassLoader(classLoader);

        dynamicImport =
                new ImportDescription(
                        Collections.singleton("com.acme.dynamic"), Collections.emptyMap());
    }

    @After
    public void tearDown() {
        executorService.shutdownNow();
    }

    @Test
    public void requiredBundleWithoutClassLoaderIsTheSourceOfItsPackage() throws Exception {
        Set<Candidate> candidates = new HashSet<>();
        candidates.add(new Candidate(importer));
        candidates.add(new Candidate(required));

        CheckPoint checkPoint = new CheckPoint(importer, dynamicImport, candidates);

        Set<CandidateWiring> wirings = checkPoint.getResolving().getWirings();
        assertEquals(1, wirings.size());
        assertSame(required, wirings.iterator().next().getCandidate().getGeneration());
    }

    @Test
    public void requiredBundleThatTheResolverDoesNotKnowGivesNoWiring() throws Exception {
        Set<Candidate> candidates = new HashSet<>();
        candidates.add(new Candidate(importer));

        CheckPoint checkPoint = new CheckPoint(importer, dynamicImport, candidates);

        assertTrue(checkPoint.getResolving().getWirings().isEmpty());
    }

    private BundleGeneration generation(long bundleId) {
        MockBundleStore bundleStore = new MockBundleStore(bundleId, "mock:" + bundleId);
        BundleController controller = new BundleController(framework, bundleStore);

        return new BundleGeneration(controller, new MockArchiveStore());
    }

    private BundleClassLoader classLoader(BundleGeneration generation, Wire requiredWire)
            throws BundleException {
        List<Wire> requiredWires = Collections.singletonList(requiredWire);

        return new BundleClassLoader(
                framework,
                generation,
                Collections.emptySet(),
                requiredWires,
                new String[0],
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptySet());
    }
}
