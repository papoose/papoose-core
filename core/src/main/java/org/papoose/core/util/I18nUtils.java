// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import org.papoose.core.L18nResourceBundle;
import org.papoose.core.spi.ArchiveStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Static methods for locales and localized resource bundles. */
public class I18nUtils {
    /**
     * Generate a list of locales to support the specific search order specified in Section 3.10
     * Localization.
     *
     * @param locale the seed locale
     * @return a list of locales in a specific order
     */
    public static List<Locale> generateLocaleList(Locale locale) {
        List<Locale> result = new ArrayList<>(3);
        String language = locale.getLanguage();
        int languageLength = language.length();
        String country = locale.getCountry();
        int countryLength = country.length();
        String variant = locale.getVariant();
        int variantLength = variant.length();

        if (languageLength + countryLength + variantLength == 0) {
            return result;
        }

        if (languageLength > 0) {
            result.add(new Locale(language));
        }

        if (countryLength + variantLength == 0) {
            return result;
        }

        if (countryLength > 0) {
            result.add(new Locale(language, country));
        }

        if (variantLength == 0) {
            return result;
        }

        result.add(new Locale(language, country, variant));

        return result;
    }

    /**
     * Attempt to obtain a resource bundle from an archive store, setting it's parent if one is
     * found. If a resource bundle is not found then the parent is returned.
     *
     * @param store the archive store to attempt to obtain the resource bundle
     * @param parent the parent to use if a resource bundle is found
     * @param locale the locale to use to attempt to obtain the resource bundle
     * @return the resource bundle if one is found, else parent
     */
    public static L18nResourceBundle loadResourceBundle(
            ArchiveStore store, L18nResourceBundle parent, Locale locale) {
        L18nResourceBundle resourceBundle = store.getResourceBundle(locale);
        if (resourceBundle != null) {
            resourceBundle.setParent(parent);
            return resourceBundle;
        } else {
            return parent;
        }
    }

    /**
     * Loads the localization entry of a locale from the first archive store that has the entry. The
     * method asks the stores in list order with {@link ArchiveStore#getResourceBundle(String,
     * Locale)}. A store that returns {@code null} has no entry. A store with a malformed entry also
     * has no entry.
     *
     * @param stores the archive stores to search, in search order
     * @param baseName the base name of the localization entries
     * @param parent the parent of the resource bundle that the method finds
     * @param locale the locale of the entry, or {@code null} for the entry without a locale
     * @return the resource bundle of the first entry found, with {@code parent} as its parent, or
     *     {@code parent} if no store has the entry
     */
    public static L18nResourceBundle loadResourceBundle(
            List<ArchiveStore> stores, String baseName, L18nResourceBundle parent, Locale locale) {
        for (ArchiveStore store : stores) {
            L18nResourceBundle resourceBundle = readResourceBundle(store, baseName, locale);
            if (resourceBundle != null) {
                resourceBundle.setParent(parent);
                return resourceBundle;
            }
        }

        return parent;
    }

    private static L18nResourceBundle readResourceBundle(
            ArchiveStore store, String baseName, Locale locale) {
        try {
            return store.getResourceBundle(baseName, locale);
        } catch (IllegalArgumentException iae) {
            // The localization entry has a malformed Unicode escape.
            return null;
        }
    }

    /**
     * Parse a string to obtain a Locale instance.
     *
     * <p>I don't know why <code>Locale</code> doesn't have a handy utility method to do this.
     *
     * @param locale a locale in string form
     * @return a <code>Locale</code> instance parsed from the local string
     */
    public static Locale parseLocale(String locale) {
        String[] tokens = locale.split("_", 3);
        if (tokens.length == 3) {
            return new Locale(tokens[0], tokens[1], tokens[2]);
        }
        if (tokens.length == 2) {
            return new Locale(tokens[0], tokens[1]);
        }
        return new Locale(tokens[0]);
    }

    private I18nUtils() {}
}
