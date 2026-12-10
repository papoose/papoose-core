// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import org.osgi.framework.Bundle;

import org.papoose.core.Papoose;

/**
 *
 */
public interface StartLevelStore
{
    void start(Papoose framework);

    void stop();

    int getBundleStartLevel(Bundle bundle);

    void setBundleStartLevel(Bundle bundle, int bundleStartLevel);

    void clearBundleStartLevel(Bundle bundle);

    int getInitialBundleStartLevel();

    void setInitialBundleStartLevel(int initialBundleStartLevel);
}
