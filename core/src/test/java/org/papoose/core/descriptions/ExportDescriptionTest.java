// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Tests the reference count and the directive collections of {@link ExportDescription}. */
public class ExportDescriptionTest {
    @Test
    public void referenceCountDoesNotLoseUpdatesFromConcurrentThreads() throws Exception {
        final ExportDescription description =
                new ExportDescription(Collections.singleton("a.b"), new HashMap<>());
        final int threadCount = 8;
        final int perThread = 200_000;

        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            Thread thread =
                    new Thread(
                            () -> {
                                for (int n = 0; n < perThread; n++) {
                                    description.incrementReferenceCount();
                                }
                            });
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads) {
            thread.join();
        }

        assertEquals(threadCount * perThread, description.getReferenceCount());
    }

    @Test
    public void directiveGettersReturnUnmodifiableCollections() {
        ExportDescription description = description();
        description.setUses(new HashSet<>(Collections.singleton("com.acme")));
        description.setMandatory(new ArrayList<>(Collections.singletonList("vendor")));
        description.setInclude(new ArrayList<>(Collections.singletonList(new String[] {"A"})));
        description.setExclude(new ArrayList<>(Collections.singletonList(new String[] {"B"})));

        assertUnmodifiable(description.getUses());
        assertUnmodifiable(description.getMandatory());
        assertUnmodifiable(description.getInclude());
        assertUnmodifiable(description.getExclude());
    }

    @Test
    public void directiveSettersKeepCopies() {
        ExportDescription description = description();
        Set<String> uses = new HashSet<>(Collections.singleton("com.acme"));
        List<String> mandatory = new ArrayList<>(Collections.singletonList("vendor"));
        List<String[]> include = new ArrayList<>(Collections.singletonList(new String[] {"A"}));
        List<String[]> exclude = new ArrayList<>(Collections.singletonList(new String[] {"B"}));
        description.setUses(uses);
        description.setMandatory(mandatory);
        description.setInclude(include);
        description.setExclude(exclude);

        uses.clear();
        mandatory.clear();
        include.clear();
        exclude.clear();

        assertEquals(1, description.getUses().size());
        assertEquals(1, description.getMandatory().size());
        assertEquals(1, description.getInclude().size());
        assertEquals(1, description.getExclude().size());
    }

    private static ExportDescription description() {
        return new ExportDescription(Collections.singleton("a.b"), new HashMap<>());
    }

    private static void assertUnmodifiable(Collection<?> collection) {
        try {
            collection.clear();
            fail("The collection is modifiable");
        } catch (UnsupportedOperationException expected) {
            // The collection is unmodifiable.
        }
    }
}
