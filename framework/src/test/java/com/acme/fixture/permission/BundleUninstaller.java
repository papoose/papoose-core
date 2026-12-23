// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.permission;

import org.osgi.framework.Bundle;

import java.util.function.Function;

/**
 * Uninstalls a bundle with the permissions of the bundle that loads this class. A test bundle loads
 * this class, so the code of the test bundle is on the stack during the uninstall.
 */
public class BundleUninstaller implements Function<Bundle, Exception> {
    /**
     * Uninstalls a bundle.
     *
     * @param bundle the bundle to uninstall
     * @return the exception that the uninstall throws, or {@code null} if the uninstall succeeds
     */
    @Override
    public Exception apply(Bundle bundle) {
        try {
            bundle.uninstall();

            return null;
        } catch (Exception e) {
            return e;
        }
    }
}
