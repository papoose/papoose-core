// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import org.osgi.framework.BundleException;

import org.papoose.core.BundleGeneration;

/**
 *
 */
public interface StartManager
{
    public void start(BundleGeneration bundle, int options) throws BundleException;

    public void stop(BundleGeneration bundle, int options) throws BundleException;

    public void setStartLevel(int startlevel);
}
