// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import java.io.File;

import org.papoose.core.AutostartSetting;


/**
 *
 */
public interface BundleStore
{
    long getBundleId();

    String getLocation();

    File getDataRoot();

    long getLastModified();

    void markModified();

    AutostartSetting getAutostart();

    void setAutoStart(AutostartSetting setting);
}
