// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** A clock that moves only when a test advances it. */
public class ManualClock extends Clock {
    private volatile Instant instant;

    /**
     * Creates a clock.
     *
     * @param instant the time that the clock reports until a test advances it
     * @throws IllegalArgumentException if {@code instant} is {@code null}
     */
    public ManualClock(Instant instant) {
        if (instant == null) {
            throw new IllegalArgumentException("Instant cannot be null");
        }

        this.instant = instant;
    }

    /**
     * Moves the clock forward.
     *
     * @param duration the time to add
     */
    public void advance(Duration duration) {
        instant = instant.plus(duration);
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        throw new UnsupportedOperationException("ManualClock uses UTC only");
    }

    @Override
    public Instant instant() {
        return instant;
    }
}
