// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

/**
 * A test that decides whether two values are approximately equal.
 */
public interface ApproxAlgorithm
{
    /**
     * Returns whether two objects are approximately equal.
     *
     * @param object1 the first object to compare
     * @param object2 the second object to compare
     * @return {@code true} if the two objects are approximately equal
     */
    public boolean test(Object object1, Object object2);
}
