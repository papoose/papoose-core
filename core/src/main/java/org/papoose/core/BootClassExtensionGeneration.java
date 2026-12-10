// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.papoose.core.spi.ArchiveStore;


/**
 *
 */
public class BootClassExtensionGeneration extends ExtensionGeneration
{
    public BootClassExtensionGeneration(BundleController bundleController, ArchiveStore archiveStore)
    {
        super(bundleController, archiveStore);
    }
}
