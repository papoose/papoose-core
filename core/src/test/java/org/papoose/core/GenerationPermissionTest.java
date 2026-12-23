// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.security.Permissions;
import java.security.ProtectionDomain;
import java.util.PropertyPermission;

/** Tests {@link Generation#hasPermission(Object)} for fragment and extension generations. */
public class GenerationPermissionTest {
    private static final PropertyPermission READ = new PropertyPermission("a.b", "read");
    private static final PropertyPermission WRITE = new PropertyPermission("a.b", "write");

    @Test
    public void fragmentWithoutDomainHasAllPermissions() {
        assertTrue(new FragmentGeneration(null, null).hasPermission(WRITE));
    }

    @Test
    public void fragmentUsesItsDomain() {
        assertDomainIsUsed(new FragmentGeneration(null, null));
    }

    @Test
    public void extensionWithoutDomainHasAllPermissions() {
        assertTrue(new FrameworkExtensionGeneration(null, null).hasPermission(WRITE));
    }

    @Test
    public void extensionUsesItsDomain() {
        assertDomainIsUsed(new FrameworkExtensionGeneration(null, null));
    }

    @Test
    public void objectThatIsNotAPermissionIsNotHeld() {
        assertFalse(new FragmentGeneration(null, null).hasPermission("a.b"));
        assertFalse(new FrameworkExtensionGeneration(null, null).hasPermission("a.b"));
    }

    private static void assertDomainIsUsed(Generation generation) {
        Permissions permissions = new Permissions();
        permissions.add(READ);
        generation.setProtectionDomain(new ProtectionDomain(null, permissions));

        assertTrue(generation.hasPermission(READ));
        assertFalse(generation.hasPermission(WRITE));
    }
}
