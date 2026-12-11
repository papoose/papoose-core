// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.papoose.core.spi.ArchiveStore;

/** A generation of a framework extension bundle. */
public class FrameworkExtensionGeneration extends ExtensionGeneration {
    /**
     * Creates a framework extension generation.
     *
     * @param bundleController the bundle controller of the bundle
     * @param archiveStore the archive store of this generation
     */
    public FrameworkExtensionGeneration(
            BundleController bundleController, ArchiveStore archiveStore) {
        super(bundleController, archiveStore);
    }
}
