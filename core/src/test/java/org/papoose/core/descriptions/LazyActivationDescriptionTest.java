// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Tests the include and exclude sets of {@link LazyActivationDescription}. */
public class LazyActivationDescriptionTest {
    @Test
    public void getIncludeReturnsUnmodifiableSet() {
        LazyActivationDescription description = new LazyActivationDescription(true);
        description.setInclude(new HashSet<>(Collections.singleton("com.acme")));

        assertUnmodifiable(description.getInclude());
    }

    @Test
    public void getExcludeReturnsUnmodifiableSet() {
        LazyActivationDescription description = new LazyActivationDescription(true);
        description.setExclude(new HashSet<>(Collections.singleton("com.acme")));

        assertUnmodifiable(description.getExclude());
    }

    @Test
    public void setIncludeKeepsCopy() {
        LazyActivationDescription description = new LazyActivationDescription(true);
        Set<String> include = new HashSet<>(Collections.singleton("com.acme"));
        description.setInclude(include);

        include.add("org.acme");

        assertEquals(Collections.singleton("com.acme"), description.getInclude());
    }

    @Test
    public void setExcludeKeepsCopy() {
        LazyActivationDescription description = new LazyActivationDescription(true);
        Set<String> exclude = new HashSet<>(Collections.singleton("com.acme"));
        description.setExclude(exclude);

        exclude.add("org.acme");

        assertEquals(Collections.singleton("com.acme"), description.getExclude());
    }

    @Test
    public void packageOutsideIncludeIsNotTrigger() {
        LazyActivationDescription description = new LazyActivationDescription(true);
        description.setInclude(Collections.singleton("com.acme.a"));

        assertFalse(description.isTrigger("com.acme.b"));
        assertTrue(description.isTrigger("com.acme.a"));
    }

    @Test
    public void eachPackageIsTriggerWithoutDirectives() {
        LazyActivationDescription description = new LazyActivationDescription(true);

        assertTrue(description.isTrigger("com.acme.a"));
        assertTrue(description.isTrigger(""));
    }

    @Test
    public void packageInExcludeIsNotTrigger() {
        LazyActivationDescription description = new LazyActivationDescription(true);
        description.setExclude(Collections.singleton("com.acme.a"));

        assertFalse(description.isTrigger("com.acme.a"));
        assertTrue(description.isTrigger("com.acme.b"));

        description.setInclude(Collections.singleton("com.acme.a"));

        assertFalse(description.isTrigger("com.acme.a"));
    }

    private static void assertUnmodifiable(Set<String> set) {
        try {
            set.clear();
            fail("The set is modifiable");
        } catch (UnsupportedOperationException expected) {
            // The set is unmodifiable.
        }
    }
}
