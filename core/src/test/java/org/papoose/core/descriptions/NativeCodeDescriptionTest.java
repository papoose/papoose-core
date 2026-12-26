// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.papoose.core.VersionRange;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

/** Tests the natural order of {@link NativeCodeDescription}. */
public class NativeCodeDescriptionTest {
    @Test
    public void compareToOrdersByOsVersionFloorThenLanguageThenOrdinal() {
        NativeCodeDescription noVersion = description(0, null, null);
        NativeCodeDescription lowFloor = description(1, "[1.0,9)", null);
        NativeCodeDescription highFloor = description(2, "[2.0,9)", null);
        NativeCodeDescription highFloorWithLanguage = description(3, "[2.0,9)", "en");
        NativeCodeDescription highFloorWithLanguageLater = description(4, "[2.0,9)", "en");
        NativeCodeDescription noVersionWithLanguage = description(5, null, "en");

        SortedSet<NativeCodeDescription> sorted = new TreeSet<>();
        sorted.add(noVersion);
        sorted.add(lowFloor);
        sorted.add(highFloorWithLanguageLater);
        sorted.add(highFloor);
        sorted.add(noVersionWithLanguage);
        sorted.add(highFloorWithLanguage);

        assertEquals(
                Arrays.asList(
                        highFloorWithLanguage,
                        highFloorWithLanguageLater,
                        highFloor,
                        lowFloor,
                        noVersionWithLanguage,
                        noVersion),
                new ArrayList<>(sorted));
    }

    private static NativeCodeDescription description(
            int ordinal, String osVersion, String language) {
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("osname", Collections.singletonList("Linux"));
        if (osVersion != null) {
            VersionRange range = VersionRange.parseVersionRange(osVersion);
            parameters.put("osversion", Collections.singletonList(range));
        }
        if (language != null) {
            parameters.put("language", Collections.singletonList(language));
        }
        Set<String> paths = new LinkedHashSet<>();
        paths.add("lib" + ordinal + ".so");

        return new NativeCodeDescription(paths, parameters, ordinal);
    }
}
