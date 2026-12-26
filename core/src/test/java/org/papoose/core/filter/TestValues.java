// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

/** Property value types that a filter builds from the filter value with a String constructor. */
final class TestValues {
    private TestValues() {}

    /** A Comparable value that does not override equals. */
    static final class ComparableValue implements Comparable<ComparableValue> {
        private final int value;

        public ComparableValue(String value) {
            this.value = Integer.parseInt(value);
        }

        @Override
        public int compareTo(ComparableValue other) {
            return Integer.compare(value, other.value);
        }
    }

    /** A value that is Comparable only with strings and overrides equals. */
    static final class ComparableWithStringValue implements Comparable<String> {
        private final String value;

        public ComparableWithStringValue(String value) {
            this.value = value;
        }

        @Override
        public int compareTo(String other) {
            return value.compareTo(other);
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof ComparableWithStringValue
                    && value.equals(((ComparableWithStringValue) obj).value);
        }

        @Override
        public int hashCode() {
            return value.hashCode();
        }
    }

    /** A value that is not Comparable and overrides equals. */
    static final class EqualsValue {
        private final String value;

        public EqualsValue(String value) {
            this.value = value;
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof EqualsValue && value.equals(((EqualsValue) obj).value);
        }

        @Override
        public int hashCode() {
            return value.hashCode();
        }
    }
}
