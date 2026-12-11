// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.papoose.core.spi.ArchiveStore;

/** A generation of a boot class path extension bundle. */
public class BootClassExtensionGeneration extends ExtensionGeneration {
    /**
     * Creates a boot class path extension generation.
     *
     * @param bundleController the bundle controller of the bundle
     * @param archiveStore the archive store of this generation
     */
    public BootClassExtensionGeneration(
            BundleController bundleController, ArchiveStore archiveStore) {
        super(bundleController, archiveStore);
    }
}
