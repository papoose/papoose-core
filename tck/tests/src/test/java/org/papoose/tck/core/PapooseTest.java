// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.tck.core;

import static org.junit.Assert.fail;

import org.junit.Test;
import org.osgi.framework.BundleException;

/** */
public class PapooseTest extends BaseTest {
    @Test
    public void testNoSymbolicName() {
        try {
            framework
                    .getBundleContext()
                    .installBundle("mvn:org.papoose.core.tck.bundles/no-symbolic-name");
            fail("Should have failed loading bundle with missing symbolic name");
        } catch (BundleException e) {
        }
    }

    @Test
    public void testBadActivationPolicy() {
        try {
            framework
                    .getBundleContext()
                    .installBundle("mvn:org.papoose.core.tck.bundles/bad-activation-policy");
            fail("Should have failed loading bundle with bad activation policy");
        } catch (BundleException e) {
        }
    }
}
