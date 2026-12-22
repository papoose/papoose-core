// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.osgi.framework.FrameworkUtil;

import java.util.Collections;

/**
 * Tests the DN chain matching of the {@link FrameworkUtil} class that the framework exports, for
 * the DN features of the signed JAR rules of OSGi.
 */
public class DistinguishedNameMatchTest {

    @Test
    public void multiValuedRdnMatchesInAnyOrder() {
        assertTrue(matches("cn=Bob+ou=Sales,o=ACME,c=US", "ou=Sales+cn=Bob,o=ACME,c=US"));
    }

    @Test
    public void multiValuedRdnDoesNotMatchOneOfItsValues() {
        assertFalse(matches("cn=Bob+ou=Sales,o=ACME,c=US", "cn=Bob,o=ACME,c=US"));
        assertFalse(matches("cn=Bob,o=ACME,c=US", "cn=Bob+ou=Sales,o=ACME,c=US"));
    }

    @Test
    public void binaryValueMatchesTheSameStringValue() {
        assertTrue(matches("cn=#0c03426f62,o=ACME,c=US", "cn=Bob,o=ACME,c=US"));
    }

    @Test
    public void binaryValuesMatchOnlyTheSameBytes() {
        assertTrue(matches("cn=#0403010203,o=ACME,c=US", "cn=#0403010203,o=ACME,c=US"));
        assertFalse(matches("cn=#0403010203,o=ACME,c=US", "cn=#0403010204,o=ACME,c=US"));
    }

    @Test
    public void foreignAlphabetValuesMatchWithoutCase() {
        assertTrue(matches("cn=Bob,o=ÄCME,c=US", "cn=bob,o=äcme,c=us"));
    }

    @Test
    public void dnAndPatternThatDifferOnlyInCaseMatch() {
        assertTrue(matches("CN=Bob,O=ACME,C=US", "cn=bob,o=acme,c=us"));
        assertTrue(matches("cn=bob,o=acme,c=us", "CN=BOB,O=ACME,C=US"));
    }

    @Test
    public void caseIgnoreMatchRuleIgnoresInsignificantSpaces() {
        assertTrue(matches("cn=Bob  Smith,o=ACME,c=US", "cn=bob smith, o=acme, c=us"));
        assertFalse(matches("cn=Bob Smith,o=ACME,c=US", "cn=bobsmith,o=ACME,c=US"));
    }

    private static boolean matches(String dn, String pattern) {
        return FrameworkUtil.matchDistinguishedNameChain(pattern, Collections.singletonList(dn));
    }
}
