// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.papoose.core.descriptions.RequireDescription;
import org.papoose.core.descriptions.Resolution;
import org.papoose.core.descriptions.Visibility;
import org.papoose.core.mock.MockArchiveStore;
import org.papoose.core.resolver.BoundHost;
import org.papoose.core.util.AttributesWrapper;

import java.util.Collections;
import java.util.List;
import java.util.jar.Attributes;

/** Tests the require descriptions that a fragment adds to a {@link BoundHost}. */
public class BoundHostRequireBundleTest {
    @Test
    public void fragmentEntryWithOtherVisibilityIsAdded() throws Exception {
        List<RequireDescription> descriptions = bind("com.acme", "com.acme;visibility:=reexport");

        assertEquals(2, descriptions.size());
        assertEquals(Visibility.REEXPORT, descriptions.get(1).getVisibility());
    }

    @Test
    public void fragmentEntryWithOtherResolutionIsAdded() throws Exception {
        List<RequireDescription> descriptions = bind("com.acme;resolution:=optional", "com.acme");

        assertEquals(2, descriptions.size());
        assertEquals(Resolution.MANDATORY, descriptions.get(1).getResolution());
    }

    @Test
    public void fragmentEntryEqualToHostEntryIsSkipped() throws Exception {
        List<RequireDescription> descriptions =
                bind("com.acme;visibility:=reexport", "com.acme;visibility:=reexport");

        assertEquals(1, descriptions.size());
    }

    private static List<RequireDescription> bind(String hostHeader, String fragmentHeader)
            throws Exception {
        BundleGeneration host = new BundleGeneration(null, new RequiringArchiveStore(hostHeader));
        FragmentGeneration fragment =
                new FragmentGeneration(null, new RequiringArchiveStore(fragmentHeader));

        BoundHost boundHost = new BoundHost(host, Collections.singletonList(fragment));

        return boundHost.getRequireDescriptions();
    }

    private static final class RequiringArchiveStore extends MockArchiveStore {
        private final List<RequireDescription> descriptions;

        RequiringArchiveStore(String header) throws BundleException {
            Attributes headers = new Attributes();
            headers.putValue(Constants.REQUIRE_BUNDLE, header);

            this.descriptions =
                    AbstractArchiveStore.obtainBundleRequireBundle(new AttributesWrapper(headers));
        }

        @Override
        public List<RequireDescription> getRequireDescriptions() {
            return descriptions;
        }
    }
}
