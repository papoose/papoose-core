// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.Filter;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.Version;
import org.papoose.core.DefaultFilter;
import org.papoose.core.Papoose;
import org.papoose.core.VersionRange;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.filter.Expr;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Selects the native code clause of a bundle with the framework properties.
 *
 * <p>A clause is a candidate if each of its parameters matches the framework properties. The {@code
 * osname} and {@code processor} values match the properties {@link Constants#FRAMEWORK_OS_NAME} and
 * {@link Constants#FRAMEWORK_PROCESSOR}. The match ignores case and accepts the aliases of the OSGi
 * reference names. An {@code osversion} range must include the property {@link
 * Constants#FRAMEWORK_OS_VERSION}. A {@code language} value must equal the property {@link
 * Constants#FRAMEWORK_LANGUAGE}, ignoring case. A {@code selection-filter} must match the framework
 * properties. A parameter with more than one value matches if one of its values matches. A clause
 * without a parameter matches for that parameter.
 *
 * <p>The tests run in the order {@code osname}, {@code processor}, {@code osversion}, {@code
 * language}, {@code selection-filter}, and stop at the first test that fails. The selector parses
 * the selection filter of a clause only if the other tests of the clause pass.
 */
public final class NativeCodeSelector {
    private static final Map<String, Set<String>> PROCESSOR_ALIASES = new HashMap<>();
    private static final Map<String, Set<String>> OS_NAME_ALIASES = new HashMap<>();

    static {
        alias(PROCESSOR_ALIASES, "Ignite", "psc1k");
        alias(PROCESSOR_ALIASES, "PowerPC", "power", "ppc");
        alias(PROCESSOR_ALIASES, "x86", "pentium", "i386", "i486", "i586", "i686");
        alias(PROCESSOR_ALIASES, "x86-64", "amd64", "em64t", "x86_64");

        alias(OS_NAME_ALIASES, "Epoc32", "SymbianOS");
        alias(OS_NAME_ALIASES, "HPUX", "hp-ux");
        alias(OS_NAME_ALIASES, "MacOS", "Mac OS");
        alias(OS_NAME_ALIASES, "MacOSX", "Mac OS X");
        alias(OS_NAME_ALIASES, "OS2", "OS/2");
        alias(OS_NAME_ALIASES, "QNX", "procnto");
        alias(OS_NAME_ALIASES, "Windows95", "Win95", "Windows 95", "Win32");
        alias(OS_NAME_ALIASES, "Windows98", "Win98", "Windows 98", "Win32");
        alias(OS_NAME_ALIASES, "WindowsNT", "WinNT", "Windows NT", "Win32");
        alias(OS_NAME_ALIASES, "WindowsCE", "WinCE", "Windows CE");
        alias(OS_NAME_ALIASES, "Windows2000", "Win2000", "Windows 2000", "Win32");
        alias(
                OS_NAME_ALIASES,
                "Windows2003",
                "Win2003",
                "Windows 2003",
                "Win32",
                "Windows Server 2003");
        alias(OS_NAME_ALIASES, "WindowsXP", "WinXP", "Windows XP", "Win32");
        alias(OS_NAME_ALIASES, "WindowsVista", "WinVista", "Windows Vista", "Win32");
    }

    private NativeCodeSelector() {}

    /**
     * Selects the native code clause for the framework. The method sorts the candidate clauses with
     * their natural order and returns the first.
     *
     * @param framework the framework that supplies the properties and the filter parser
     * @param clauses the clauses of the Bundle-NativeCode header, in header order. The list can
     *     hold {@link NativeCodeDescription#WILDCARD} as its last element.
     * @return the selected clause, or {@code null} if no clause is a candidate and the list holds
     *     {@link NativeCodeDescription#WILDCARD}
     * @throws BundleException with the type {@link BundleException#NATIVECODE_ERROR} if no clause
     *     is a candidate and the list does not hold {@link NativeCodeDescription#WILDCARD}, if a
     *     selection filter that the method parses has invalid syntax, if the method matches a
     *     selection filter and two framework property keys differ only in case, or if a clause has
     *     an {@code osversion} parameter and the framework OS version is not a valid version
     */
    public static NativeCodeDescription select(
            Papoose framework, List<NativeCodeDescription> clauses) throws BundleException {
        List<NativeCodeDescription> candidates = new ArrayList<>();
        boolean optional = false;

        for (NativeCodeDescription clause : clauses) {
            if (clause == NativeCodeDescription.WILDCARD) {
                optional = true;
            } else if (isCandidate(framework, clause)) {
                candidates.add(clause);
            }
        }

        if (candidates.isEmpty()) {
            if (optional) {
                return null;
            }
            throw new BundleException(
                    "No native code clause matches the framework",
                    BundleException.NATIVECODE_ERROR);
        }

        return Collections.min(candidates);
    }

    private static boolean isCandidate(Papoose framework, NativeCodeDescription clause)
            throws BundleException {
        String osName = property(framework, Constants.FRAMEWORK_OS_NAME);
        if (!matchesName(clause.getOsNames(), osName, OS_NAME_ALIASES)) {
            return false;
        }

        String processor = property(framework, Constants.FRAMEWORK_PROCESSOR);
        if (!matchesName(clause.getProcessors(), processor, PROCESSOR_ALIASES)) {
            return false;
        }

        if (!matchesOsVersion(framework, clause.getOsVersionRanges())) {
            return false;
        }

        String language = property(framework, Constants.FRAMEWORK_LANGUAGE);
        if (!matchesLanguage(clause.getLanguages(), language)) {
            return false;
        }

        return matchesFilter(framework, clause.getSelectionFilters());
    }

    private static boolean matchesName(
            List<String> values, String property, Map<String, Set<String>> aliases) {
        if (values.isEmpty()) {
            return true;
        }
        if (property == null) {
            return false;
        }

        Set<String> propertyNames = canonicalNames(property, aliases);

        for (String value : values) {
            if (value.equalsIgnoreCase(property)) {
                return true;
            }

            Set<String> valueNames = canonicalNames(value, aliases);
            valueNames.retainAll(propertyNames);
            if (!valueNames.isEmpty()) {
                return true;
            }
        }

        return false;
    }

    private static boolean matchesOsVersion(Papoose framework, List<VersionRange> ranges)
            throws BundleException {
        if (ranges.isEmpty()) {
            return true;
        }

        String property = property(framework, Constants.FRAMEWORK_OS_VERSION);
        Version osVersion;
        try {
            osVersion = Version.parseVersion(property);
        } catch (IllegalArgumentException iae) {
            throw new BundleException(
                    "Invalid framework OS version: " + property,
                    BundleException.NATIVECODE_ERROR,
                    iae);
        }

        for (VersionRange range : ranges) {
            if (range.includes(osVersion)) {
                return true;
            }
        }

        return false;
    }

    private static boolean matchesLanguage(List<String> values, String property) {
        if (values.isEmpty()) {
            return true;
        }

        for (String value : values) {
            if (value.equalsIgnoreCase(property)) {
                return true;
            }
        }

        return false;
    }

    private static boolean matchesFilter(Papoose framework, List<String> filters)
            throws BundleException {
        if (filters.isEmpty()) {
            return true;
        }

        for (String value : filters) {
            Expr expr;
            try {
                expr = framework.getParser().parse(value);
            } catch (InvalidSyntaxException ise) {
                throw new BundleException(
                        "Invalid selection filter: " + value,
                        BundleException.NATIVECODE_ERROR,
                        ise);
            }

            Filter filter = new DefaultFilter(expr);
            try {
                if (filter.match(framework.getProperties())) {
                    return true;
                }
            } catch (IllegalArgumentException iae) {
                throw new BundleException(
                        "Framework properties have case variants of the same key",
                        BundleException.NATIVECODE_ERROR,
                        iae);
            }
        }

        return false;
    }

    private static Set<String> canonicalNames(String name, Map<String, Set<String>> aliases) {
        String key = name.toLowerCase(Locale.ENGLISH);
        Set<String> names = aliases.get(key);

        return names == null ? new HashSet<>() : new HashSet<>(names);
    }

    private static String property(Papoose framework, String key) {
        Object value = framework.getProperty(key);

        return value == null ? null : value.toString();
    }

    private static void alias(
            Map<String, Set<String>> aliases, String canonical, String... alternatives) {
        addCanonical(aliases, canonical, canonical);
        for (String alternative : alternatives) {
            addCanonical(aliases, alternative, canonical);
        }
    }

    private static void addCanonical(
            Map<String, Set<String>> aliases, String name, String canonical) {
        String key = name.toLowerCase(Locale.ENGLISH);

        aliases.computeIfAbsent(key, k -> new HashSet<>()).add(canonical);
    }
}
