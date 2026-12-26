// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.security.AccessController;
import java.security.PrivilegedAction;
import java.util.Collection;
import java.util.Dictionary;
import java.util.function.IntPredicate;

/** */
abstract class CompareExpr implements Expr {
    protected final String attribute;
    protected final String value;

    CompareExpr(String attribute, String value) {
        assert attribute != null;
        assert value != null;

        this.attribute = attribute;
        this.value = value;
    }

    public final boolean match(Dictionary<String, Object> dictionary) {
        Object object = dictionary.get(attribute);

        if (isScalar(object)) {
            return matchScalar(object);
        } else if (object != null && object.getClass().isArray()) {
            int length = Array.getLength(object);

            for (int i = 0; i < length; i++) {
                Object element = Array.get(object, i);
                if (isScalar(element) && matchScalar(element)) {
                    return true;
                }
            }
            return false;
        } else if (object instanceof Collection) {
            for (Object element : (Collection<?>) object) {
                if (isScalar(element) && matchScalar(element)) {
                    return true;
                }
            }
            return false;
        } else {
            return false;
        }
    }

    /**
     * Compares a property value with the filter value that was converted to the type of the
     * property value.
     *
     * @param propertyValue the scalar property value, never {@code null}
     * @param converted the filter value as an object of the type of the property value, never
     *     {@code null}
     * @return {@code true} if the pair satisfies the operator
     */
    protected abstract boolean testPair(Object propertyValue, Object converted);

    /**
     * Returns whether two values are equal by the filter equality rule.
     *
     * @param propertyValue the scalar property value
     * @param converted the filter value as an object of the type of the property value
     * @return {@code true} if the two values are equal
     * @see #compare(Object, Object, IntPredicate)
     */
    static boolean isEqual(Object propertyValue, Object converted) {
        return compare(propertyValue, converted, result -> result == 0);
    }

    /**
     * Compares two values. A {@link Comparable} property value uses {@code compareTo}. Other
     * property values, and values that are not comparable with their own type, use {@code equals}.
     *
     * @param propertyValue the scalar property value
     * @param converted the filter value as an object of the type of the property value
     * @param accepts the test for the result of {@code compareTo}
     * @return {@code true} if {@code accepts} accepts the result of {@code compareTo}, or if {@code
     *     equals} applies and the two values are equal
     */
    @SuppressWarnings("unchecked")
    static boolean compare(Object propertyValue, Object converted, IntPredicate accepts) {
        if (!(propertyValue instanceof Comparable)) {
            return propertyValue.equals(converted);
        }

        int result;
        try {
            result = ((Comparable<Object>) propertyValue).compareTo(converted);
        } catch (ClassCastException e) {
            // The type implements Comparable for a different type.
            return propertyValue.equals(converted);
        }

        return accepts.test(result);
    }

    private boolean matchScalar(Object propertyValue) {
        Object converted = convert(propertyValue, value);

        return converted != null && testPair(propertyValue, converted);
    }

    /**
     * Converts the filter value to the type of a property value.
     *
     * @param object the scalar property value
     * @param value the filter value
     * @return the filter value as an object of the type of {@code object}, or {@code null} if the
     *     filter value does not convert to that type
     */
    protected final Object convert(Object object, String value) {
        try {
            if (object instanceof String) {
                return value;
            } else if (object instanceof Integer) {
                return Integer.parseInt(value);
            } else if (object instanceof Long) {
                return Long.parseLong(value);
            } else if (object instanceof Float) {
                return Float.parseFloat(value);
            } else if (object instanceof Double) {
                return Double.parseDouble(value);
            } else if (object instanceof Byte) {
                return Byte.parseByte(value);
            } else if (object instanceof Short) {
                return Short.parseShort(value);
            } else if (object instanceof Character) {
                return value.length() == 1 ? value.charAt(0) : null;
            } else if (object instanceof Boolean) {
                return Boolean.parseBoolean(value);
            } else {
                return construct(object.getClass(), value);
            }
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Object construct(Class<?> type, String value) {
        try {
            Constructor<?> constructor = type.getConstructor(String.class);

            if (!Modifier.isPublic(type.getModifiers()) && !makeAccessible(constructor)) {
                return null;
            }

            return constructor.newInstance(value);
        } catch (NoSuchMethodException
                | SecurityException
                | IllegalAccessException
                | InvocationTargetException
                | InstantiationException e) {
            return null;
        }
    }

    private static boolean makeAccessible(final Constructor<?> constructor) {
        return AccessController.doPrivileged(
                (PrivilegedAction<Boolean>)
                        () -> {
                            try {
                                constructor.setAccessible(true);
                                return true;
                            } catch (RuntimeException e) {
                                // The security manager or the module system refuses access.
                                return false;
                            }
                        });
    }

    protected static boolean isScalar(Object object) {
        if (object instanceof String) {
            return true;
        } else if (object instanceof Integer) {
            return true;
        } else if (object instanceof Long) {
            return true;
        } else if (object instanceof Float) {
            return true;
        } else if (object instanceof Double) {
            return true;
        } else if (object instanceof Byte) {
            return true;
        } else if (object instanceof Short) {
            return true;
        } else if (object instanceof Character) {
            return true;
        } else if (object instanceof Boolean) {
            return true;
        } else {
            try {
                return (object != null && object.getClass().getConstructor(String.class) != null);
            } catch (NoSuchMethodException e) {
                return false;
            } catch (SecurityException e) {
                return false;
            }
        }
    }
}
