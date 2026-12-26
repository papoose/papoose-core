// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

/** The Apache Felix project seemed to have a nice default implementation. */
public class DefaultApproxAlgorithm implements ApproxAlgorithm {
    /**
     * The maximum difference, in percent, between two values that this algorithm accepts as
     * approximate.
     */
    public static final int APPROX_CRITERIA = 10;

    /**
     * Test if two objects are approximate. The two objects that are passed must have the same type.
     *
     * <p>Approximate for numerical values involves a difference of less than APPROX_CRITERIA
     * Approximate for string values is calculated by using the Levenshtein distance between strings
     * and is case insensitive. The test removes all white space from both strings before it
     * calculates the distance. Lesser than APPROX_CRITERIA of difference is considered as
     * approximate. Two characters that are equal when the test ignores case are approximate.
     *
     * <p>Supported types only include the following subclasses of Number: - Byte - Double - Float -
     * Int - Long - Short - BigInteger - BigDecimal As subclasses of Number must provide methods to
     * convert the represented numeric value to byte, double, float, int, long, and short. (see API)
     *
     * @param obj1 first object to be tested
     * @param obj2 second object to be tested
     * @return true if they are approximate
     */
    public boolean test(Object obj1, Object obj2) {
        if (obj1 instanceof Byte) {
            byte value1 = (Byte) obj1;
            byte value2 = (Byte) obj2;
            return (value2 >= (value1 - ((Math.abs(value1) * (byte) APPROX_CRITERIA) / (byte) 100))
                    && value2
                            <= (value1
                                    + ((Math.abs(value1) * (byte) APPROX_CRITERIA) / (byte) 100)));
        } else if (obj1 instanceof Character) {
            char value1 = (Character) obj1;
            char value2 = (Character) obj2;
            if (Character.toLowerCase(value1) == Character.toLowerCase(value2)
                    || Character.toUpperCase(value1) == Character.toUpperCase(value2)) {
                return true;
            }
            return (value2 >= (value1 - ((Math.abs(value1) * (char) APPROX_CRITERIA) / (char) 100))
                    && value2
                            <= (value1
                                    + ((Math.abs(value1) * (char) APPROX_CRITERIA) / (char) 100)));
        } else if (obj1 instanceof Double) {
            double value1 = (Double) obj1;
            double value2 = (Double) obj2;
            return (value2
                            >= (value1
                                    - ((Math.abs(value1) * (double) APPROX_CRITERIA)
                                            / (double) 100))
                    && value2
                            <= (value1
                                    + ((Math.abs(value1) * (double) APPROX_CRITERIA)
                                            / (double) 100)));
        } else if (obj1 instanceof Float) {
            float value1 = (Float) obj1;
            float value2 = (Float) obj2;
            return (value2
                            >= (value1
                                    - ((Math.abs(value1) * (float) APPROX_CRITERIA) / (float) 100))
                    && value2
                            <= (value1
                                    + ((Math.abs(value1) * (float) APPROX_CRITERIA)
                                            / (float) 100)));
        } else if (obj1 instanceof Integer) {
            int value1 = (Integer) obj1;
            int value2 = (Integer) obj2;
            return (value2 >= (value1 - ((Math.abs(value1) * APPROX_CRITERIA) / 100))
                    && value2 <= (value1 + ((Math.abs(value1) * APPROX_CRITERIA) / 100)));
        } else if (obj1 instanceof Long) {
            long value1 = (Long) obj1;
            long value2 = (Long) obj2;
            return (value2 >= (value1 - ((Math.abs(value1) * (long) APPROX_CRITERIA) / (long) 100))
                    && value2
                            <= (value1
                                    + ((Math.abs(value1) * (long) APPROX_CRITERIA) / (long) 100)));
        } else if (obj1 instanceof Short) {
            short value1 = (Short) obj1;
            short value2 = (Short) obj2;
            return (value2
                            >= (value1
                                    - ((Math.abs(value1) * (short) APPROX_CRITERIA) / (short) 100))
                    && value2
                            <= (value1
                                    + ((Math.abs(value1) * (short) APPROX_CRITERIA)
                                            / (short) 100)));
        } else if (obj1 instanceof String) {
            String value1 = removeWhitespace((String) obj1).toLowerCase();
            String value2 = removeWhitespace(obj2.toString()).toLowerCase();
            int distance = levenshteinDistance(value1, value2);
            int size = value1.length();
            return (distance <= ((size * APPROX_CRITERIA) / 100));
        } else {
            return false;
        }
    }

    /**
     * Compute the Levenshtein distance
     *
     * <p>Levenshtein distance (LD) is a measure of the similarity between two strings, which we
     * will refer to as the source string (s) and the target string (t). The distance is the number
     * of deletions, insertions, or substitutions required to transform s into t.
     *
     * @param s the source string
     * @param t the target string
     * @return the Levenshtein distance between s and t
     * @see <a href="http://www.merriampark.com/ld.htm">http://www.merriampark.com/ld.htm</a>
     */
    public static int levenshteinDistance(String s, String t) {
        int[][] d; // matrix
        int n; // length of s
        int m; // length of t
        int i; // iterates through s
        int j; // iterates through t
        char si; // ith character of s
        char tj; // jth character of t
        int cost; // cost

        // Step 1

        n = s.length();
        m = t.length();

        if (n == 0) {
            return m;
        }
        if (m == 0) {
            return n;
        }

        d = new int[n + 1][m + 1];

        // Step 2

        for (i = 0; i <= n; i++) {
            d[i][0] = i;
        }
        for (j = 0; j <= m; j++) {
            d[0][j] = j;
        }

        // Step 3

        for (i = 1; i <= n; i++) {
            si = s.charAt(i - 1);

            // Step 4

            for (j = 1; j <= m; j++) {
                tj = t.charAt(j - 1);

                // Step 5

                if (si == tj) {
                    cost = 0;
                } else {
                    cost = 1;
                }

                // Step 6

                d[i][j] = minimum(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost);
            }
        }

        // Step 7

        return d[n][m];
    }

    private static String removeWhitespace(String string) {
        StringBuilder builder = new StringBuilder(string.length());

        for (int i = 0; i < string.length(); i++) {
            char c = string.charAt(i);
            if (!Character.isWhitespace(c)) {
                builder.append(c);
            }
        }

        return builder.toString();
    }

    private static int minimum(int a, int b, int c) {
        int mi = a;
        if (b < mi) {
            mi = b;
        }
        if (c < mi) {
            mi = c;
        }
        return mi;
    }
}
