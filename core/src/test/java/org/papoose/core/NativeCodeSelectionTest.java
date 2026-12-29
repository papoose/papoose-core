// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.mock.MockArchiveStore;
import org.papoose.core.mock.MockStore;
import org.papoose.core.util.AttributesWrapper;
import org.papoose.core.util.BundleUtils;
import org.papoose.core.util.NativeCodeSelector;

import java.util.List;
import java.util.Properties;
import java.util.SortedSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.jar.Attributes;

/** Tests the selection of a native code clause. */
public class NativeCodeSelectionTest {
    private ExecutorService executorService;
    private Properties properties;

    @Before
    public void setUp() {
        executorService = Executors.newSingleThreadExecutor();
        properties = new Properties();
        properties.setProperty(Constants.FRAMEWORK_OS_NAME, "Linux");
        properties.setProperty(Constants.FRAMEWORK_PROCESSOR, "x86-64");
        properties.setProperty(Constants.FRAMEWORK_OS_VERSION, "2.6.0");
        properties.setProperty(Constants.FRAMEWORK_LANGUAGE, "en");
    }

    @After
    public void tearDown() {
        executorService.shutdownNow();
    }

    @Test
    public void osNameMatchIgnoresCase() throws Exception {
        assertSelectedOrdinal(0, "a.so; osname=linux; processor=x86-64");
    }

    @Test
    public void clauseWithOtherOsNameIsNotSelected() throws Exception {
        assertNull(select("a.so; osname=QNX; processor=x86-64, *"));
    }

    @Test
    public void clauseIsSelectedWhenOsVersionRangeIncludesOsVersion() throws Exception {
        assertSelectedOrdinal(0, "a.so; osname=Linux; processor=x86-64; osversion=\"[2.0,3.0)\"");
    }

    @Test
    public void clauseIsNotSelectedWhenOsVersionRangeExcludesOsVersion() throws Exception {
        assertNull(select("a.so; osname=Linux; processor=x86-64; osversion=\"(1000,10000]\", *"));
    }

    @Test
    public void processorMatchIgnoresCase() throws Exception {
        assertSelectedOrdinal(0, "a.so; osname=Linux; processor=X86-64");
    }

    @Test
    public void clauseWithOtherProcessorIsNotSelected() throws Exception {
        assertNull(select("a.so; osname=Linux; processor=sparc, *"));
    }

    @Test
    public void languageMatchIgnoresCase() throws Exception {
        assertSelectedOrdinal(0, "a.so; osname=Linux; processor=x86-64; language=EN");
    }

    @Test
    public void clauseWithOtherLanguageIsNotSelected() throws Exception {
        assertNull(select("a.so; osname=Linux; processor=x86-64; language=zz, *"));
    }

    @Test
    public void clauseIsSelectedWhenSelectionFilterMatches() throws Exception {
        properties.setProperty("com.acme.windowing", "gtk");

        assertSelectedOrdinal(
                0,
                "a.so; osname=Linux; processor=x86-64;"
                        + " selection-filter=\"(com.acme.windowing=gtk)\"");
    }

    @Test
    public void clauseIsNotSelectedWhenSelectionFilterDoesNotMatch() throws Exception {
        properties.setProperty("com.acme.windowing", "gtk");

        assertNull(
                select(
                        "a.so; osname=Linux; processor=x86-64;"
                                + " selection-filter=\"(com.acme.windowing=qt)\", *"));
    }

    @Test
    public void duplicateParameterValuesAreOred() throws Exception {
        properties.setProperty(Constants.FRAMEWORK_OS_NAME, "WindowsXP");
        properties.setProperty(Constants.FRAMEWORK_OS_VERSION, "3.1");
        properties.setProperty(Constants.FRAMEWORK_PROCESSOR, "x86");

        assertSelectedOrdinal(
                0,
                "/lib/http.DLL; osname=Windows95; osversion=\"3.1\"; osname=WindowsXP;"
                        + " osversion=\"5.1\"; processor=x86");

        properties.setProperty(Constants.FRAMEWORK_LANGUAGE, "en");

        assertSelectedOrdinal(
                0, "a.dll; osname=WindowsXP; processor=x86; language=zz; language=en");
    }

    @Test
    public void processorAliasOfFrameworkPropertyMatchesCanonicalName() throws Exception {
        properties.setProperty(Constants.FRAMEWORK_PROCESSOR, "amd64");

        assertSelectedOrdinal(0, "a.so; osname=Linux; processor=x86-64");
    }

    @Test
    public void osNameAliasOfFrameworkPropertyMatchesCanonicalName() throws Exception {
        properties.setProperty(Constants.FRAMEWORK_OS_NAME, "Mac OS X");

        assertSelectedOrdinal(0, "a.so; osname=MacOSX; processor=x86-64");
    }

    @Test
    public void aliasInClauseMatchesCanonicalFrameworkProperty() throws Exception {
        properties.setProperty(Constants.FRAMEWORK_OS_NAME, "WindowsXP");
        properties.setProperty(Constants.FRAMEWORK_PROCESSOR, "x86");

        assertSelectedOrdinal(0, "a.dll; osname=win32; processor=i386");

        properties.setProperty(Constants.FRAMEWORK_OS_NAME, "WindowsCE");

        assertNull(select("a.dll; osname=win32; processor=i386, *"));
    }

    @Test
    public void noMatchWithOptionalClauseSelectsNothing() throws Exception {
        assertNull(select("a.so; osname=QNX; processor=x86, *"));
    }

    @Test
    public void clauseWithoutOsVersionAndLanguageIsSelected() throws Exception {
        assertSelectedOrdinal(0, "a.so; osname=Linux; processor=x86-64");
    }

    @Test
    public void clauseWithHigherOsVersionFloorIsSelected() throws Exception {
        String low = "low.so; osname=Linux; processor=x86-64; osversion=\"[1.0,9)\"";
        String high = "high.so; osname=Linux; processor=x86-64; osversion=\"[2.0,9)\"";
        String none = "none.so; osname=Linux; processor=x86-64";

        assertSelectedPath("high.so", low + ", " + high + ", " + none);
        assertSelectedPath("high.so", none + ", " + low + ", " + high);
        assertSelectedPath("high.so", high + ", " + none + ", " + low);
    }

    @Test
    public void clauseWithLanguageIsSelectedBeforeClauseWithout() throws Exception {
        assertSelectedOrdinal(
                1,
                "a.so; osname=Linux; processor=x86-64; osversion=\"[2.0,9)\","
                        + " b.so; osname=Linux; processor=x86-64; osversion=\"[2.0,9)\";"
                        + " language=en");
    }

    @Test
    public void firstClauseInHeaderIsSelectedOnTie() throws Exception {
        assertSelectedOrdinal(
                0,
                "a.so; osname=Linux; processor=x86-64; language=en,"
                        + " b.so; osname=Linux; processor=x86-64; language=en");
    }

    @Test
    public void noMatchWithoutOptionalClauseThrowsNativeCodeError() throws Exception {
        assertNativeCodeError("a.so; osname=QNX; processor=x86");
    }

    @Test
    public void invalidFilterOfEvaluatedClauseThrowsNativeCodeError() throws Exception {
        assertNativeCodeError(
                "a.so; osname=Linux; processor=x86-64; selection-filter=\"(invalid\", *");
    }

    @Test
    public void filterWithCaseVariantsOfPropertyThrowsNativeCodeError() throws Exception {
        properties.setProperty("window.system", "x11");
        properties.setProperty("Window.System", "x11");

        assertNativeCodeError(
                "a.so; osname=Linux; processor=x86-64;"
                        + " selection-filter=\"(window.system=x11)\", *");
    }

    @Test
    public void invalidFilterOfClauseWithOtherOsNameIsIgnored() throws Exception {
        assertSelectedOrdinal(
                1,
                "a.so; osname=QNX; processor=x86-64; selection-filter=\"(invalid\","
                        + " b.so; osname=Linux; processor=x86-64");
        assertSelectedOrdinal(
                1,
                "a.so; osname=Linux; processor=sparc; selection-filter=\"(invalid\","
                        + " b.so; osname=Linux; processor=x86-64");
    }

    @Test
    public void invalidFilterOfUnmatchedClauseWithOptionalSelectsNothing() throws Exception {
        assertNull(select("a.so; osname=QNX; processor=x86-64; selection-filter=\"(invalid\", *"));
    }

    @Test
    public void onlyFirstSortedClauseIsAssignedToStore() throws Exception {
        List<NativeCodeDescription> clauses =
                parse(
                        "a.so; osname=Linux; processor=x86-64,"
                                + " b.so; osname=Linux; processor=x86-64; osversion=\"[2.0,9)\","
                                + " c.so; osname=Linux; processor=x86-64; language=en");
        RecordingArchiveStore archiveStore = new RecordingArchiveStore(clauses, null);

        BundleUtils.processNativeCodeDescriptions(framework(), archiveStore);

        assertEquals(1, archiveStore.assigned.size());
        assertSame(clauses.get(1), archiveStore.assigned.first());
    }

    @Test
    public void storeFailureIsReportedAsNativeCodeError() throws Exception {
        List<NativeCodeDescription> clauses = parse("a.so; osname=Linux; processor=x86-64");
        BundleException failure = new BundleException("missing library");
        RecordingArchiveStore archiveStore = new RecordingArchiveStore(clauses, failure);

        try {
            BundleUtils.processNativeCodeDescriptions(framework(), archiveStore);
            fail("The method did not throw BundleException");
        } catch (BundleException be) {
            assertEquals(BundleException.NATIVECODE_ERROR, be.getType());
            assertSame(failure, be.getCause());
        }
    }

    private void assertSelectedOrdinal(int ordinal, String header) throws Exception {
        List<NativeCodeDescription> clauses = parse(header);

        NativeCodeDescription selected = NativeCodeSelector.select(framework(), clauses);

        assertSame(clauses.get(ordinal), selected);
    }

    private void assertSelectedPath(String path, String header) throws Exception {
        NativeCodeDescription selected = select(header);

        assertEquals(path, selected.getPaths().iterator().next());
    }

    private void assertNativeCodeError(String header) throws Exception {
        try {
            select(header);
            fail("The selection did not throw BundleException");
        } catch (BundleException be) {
            assertEquals(BundleException.NATIVECODE_ERROR, be.getType());
        }
    }

    private NativeCodeDescription select(String header) throws Exception {
        List<NativeCodeDescription> clauses = parse(header);

        return NativeCodeSelector.select(framework(), clauses);
    }

    private Papoose framework() {
        return new Papoose(new MockStore(), executorService, properties);
    }

    private static List<NativeCodeDescription> parse(String header) throws BundleException {
        Attributes attributes = new Attributes();
        attributes.putValue(Constants.BUNDLE_NATIVECODE, header);
        Attributes headers = new AttributesWrapper(attributes);

        return AbstractArchiveStore.obtainBundleNativeCodeList(headers);
    }

    private static final class RecordingArchiveStore extends MockArchiveStore {
        private final List<NativeCodeDescription> clauses;
        private final BundleException failure;
        private SortedSet<NativeCodeDescription> assigned;

        RecordingArchiveStore(List<NativeCodeDescription> clauses, BundleException failure) {
            this.clauses = clauses;
            this.failure = failure;
        }

        @Override
        public List<NativeCodeDescription> getBundleNativeCodeList() {
            return clauses;
        }

        @Override
        public void assignNativeCodeDescriptions(
                SortedSet<NativeCodeDescription> nativeCodeDescriptions) throws BundleException {
            if (failure != null) {
                throw failure;
            }
            assigned = nativeCodeDescriptions;
        }
    }
}
