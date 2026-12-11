// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.mock;

import org.osgi.framework.BundleException;
import org.papoose.core.BundleGeneration;
import org.papoose.core.Generation;
import org.papoose.core.Papoose;
import org.papoose.core.PapooseException;
import org.papoose.core.descriptions.ImportDescription;
import org.papoose.core.spi.Resolver;
import org.papoose.core.spi.Solution;

import java.util.Set;

/** */
public class MockResolver implements Resolver {
    public void start(Papoose framework) throws PapooseException {}

    public void stop() {}

    public void added(Generation bundle) {}

    public void removed(Generation bundle) {}

    public Set<Solution> resolve(Generation bundle) throws BundleException {
        return null;
    }

    public Set<Solution> resolve(
            BundleGeneration bundleGeneration, ImportDescription importDescription)
            throws BundleException {
        return null;
    }
}
