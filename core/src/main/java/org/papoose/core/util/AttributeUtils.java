// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.Version;
import org.papoose.core.descriptions.ExportDescription;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.jar.Attributes;

/** Static methods that read manifest attributes. */
@SuppressWarnings({"deprecation"})
public class AttributeUtils {
    /**
     * Returns a read-only dictionary view of manifest attributes. The {@code put} and {@code
     * remove} methods of the view throw {@link UnsupportedOperationException}.
     *
     * @param attributes the manifest attributes
     * @return a read-only dictionary of the attribute names and values
     */
    public static Dictionary<String, String> allocateReadOnlyDictionary(
            final Attributes attributes) {
        return new Dictionary<String, String>() {
            public int size() {
                return attributes.size();
            }

            public boolean isEmpty() {
                return attributes.isEmpty();
            }

            public Enumeration<String> keys() {
                Set<String> set = new HashSet<>();
                for (Object key : attributes.keySet()) {
                    set.add(key.toString());
                }
                return Collections.enumeration(set);
            }

            public Enumeration<String> elements() {
                List<String> values = new ArrayList<>(attributes.size());
                for (Object value : attributes.values()) {
                    values.add(value.toString());
                }
                return Collections.enumeration(values);
            }

            public String get(Object key) {
                return attributes.getValue((String) key);
            }

            public String put(String key, String value) {
                throw new UnsupportedOperationException("Read-only dictionary");
            }

            public String remove(Object key) {
                throw new UnsupportedOperationException("Read-only dictionary");
            }
        };
    }

    /**
     * Returns a read-only dictionary view of manifest attributes with localized values. The {@code
     * put} and {@code remove} methods of the view throw {@link UnsupportedOperationException}.
     *
     * <p>If a value starts with {@code %}, the view removes the {@code %} and uses the remaining
     * text as a key in the resource bundle. If the resource bundle contains the key, the view
     * returns the localized string. Otherwise, the view returns the value without the {@code %}.
     *
     * @param attributes the manifest attributes
     * @param resourceBundle the resource bundle for localized values, or {@code null}
     * @return a read-only dictionary of the attribute names and localized values
     */
    public static Dictionary<String, String> allocateReadOnlyI18nDictionary(
            final Attributes attributes, final ResourceBundle resourceBundle) {
        return new Dictionary<String, String>() {
            public int size() {
                return attributes.size();
            }

            public boolean isEmpty() {
                return attributes.isEmpty();
            }

            public Enumeration<String> keys() {
                Set<String> set = new HashSet<>();
                for (Object key : attributes.keySet()) {
                    set.add(key.toString());
                }
                return Collections.enumeration(set);
            }

            public Enumeration<String> elements() {
                return new Enumeration<String>() {
                    final Enumeration<Object> enumeration =
                            Collections.enumeration(attributes.values());

                    public boolean hasMoreElements() {
                        return enumeration.hasMoreElements();
                    }

                    public String nextElement() {
                        return localize(enumeration.nextElement().toString());
                    }
                };
            }

            public String get(Object key) {
                return localize(attributes.getValue((String) key));
            }

            protected String localize(String result) {
                if (result != null && result.length() > 0 && result.charAt(0) == '%') {
                    result = result.substring(1);

                    if (resourceBundle != null) {
                        try {
                            result = resourceBundle.getString(result);
                        } catch (MissingResourceException ignore) {
                            // The resource bundle has no entry for the key. The result stays the
                            // key text.
                        }
                    }
                }
                return result;
            }

            public String put(String key, String value) {
                throw new UnsupportedOperationException("Read-only dictionary");
            }

            public String remove(Object key) {
                throw new UnsupportedOperationException("Read-only dictionary");
            }
        };
    }

    /**
     * Parses the value of an {@code Export-Package} header into export descriptions.
     *
     * <p>If an export has no {@code version} attribute, this method uses the {@code
     * specification-version} attribute. If both are absent, this method uses {@link
     * ExportDescription#DEFAULT_VERSION}. This method adds the bundle symbolic name and the bundle
     * version as attributes of each export.
     *
     * @param value the value of the {@code Export-Package} header
     * @param bundleSymbolicName the symbolic name of the bundle that exports the packages
     * @param bundleVersion the version of the bundle that exports the packages
     * @return the export descriptions, in header order
     * @throws BundleException if the {@code version} and {@code specification-version} attributes
     *     do not match, if an export sets the {@code bundle-symbolic-name} or {@code
     *     bundle-version} attribute, or if the header is not valid
     */
    public static List<ExportDescription> parseBundleExportList(
            String value, String bundleSymbolicName, Version bundleVersion) throws BundleException {
        String[] exportDescriptions = Util.split(value, ",");
        List<ExportDescription> result = new ArrayList<>(exportDescriptions.length);

        for (String exportDescription : exportDescriptions) {
            Set<String> paths = new HashSet<>(1);
            Map<String, Object> parameters = new HashMap<>();
            ExportDescription description = new ExportDescription(paths, parameters);

            Util.parseParameters(exportDescription, description, parameters, true, paths);

            if (parameters.containsKey(Constants.PACKAGE_SPECIFICATION_VERSION)) {
                parameters.put(
                        Constants.PACKAGE_SPECIFICATION_VERSION,
                        Version.parseVersion(
                                (String) parameters.get(Constants.PACKAGE_SPECIFICATION_VERSION)));
            }

            if (!parameters.containsKey(Constants.VERSION_ATTRIBUTE)) {
                if (parameters.containsKey(Constants.PACKAGE_SPECIFICATION_VERSION)) {
                    parameters.put(
                            Constants.VERSION_ATTRIBUTE,
                            parameters.get(Constants.PACKAGE_SPECIFICATION_VERSION));
                } else {
                    parameters.put(Constants.VERSION_ATTRIBUTE, ExportDescription.DEFAULT_VERSION);
                }
            } else {
                parameters.put(
                        Constants.VERSION_ATTRIBUTE,
                        Version.parseVersion((String) parameters.get("version")));
            }

            if (parameters.containsKey(Constants.PACKAGE_SPECIFICATION_VERSION)
                    && !parameters
                            .get(Constants.PACKAGE_SPECIFICATION_VERSION)
                            .equals(parameters.get(Constants.VERSION_ATTRIBUTE))) {
                throw new BundleException("version and specification-version do not match");
            }

            if (parameters.containsKey(Constants.BUNDLE_SYMBOLICNAME_ATTRIBUTE)) {
                throw new BundleException(
                        "Attempted to set bundle-symbolic-name in Export-Package");
            }

            if (parameters.containsKey(Constants.BUNDLE_VERSION_ATTRIBUTE)) {
                throw new BundleException("Attempted to set bundle-version in Export-Package");
            }

            parameters.put(Constants.BUNDLE_SYMBOLICNAME_ATTRIBUTE, bundleSymbolicName);
            parameters.put(Constants.BUNDLE_VERSION_ATTRIBUTE, bundleVersion);

            result.add(description);
        }
        return result;
    }

    private AttributeUtils() {}
}
