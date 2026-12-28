package com.belacca.storylink;

/**
 * Monotonic request token used to discard stale lookups and cards.
 */
public final class RequestGate {
    private long current;

    public synchronized long begin() {
        return ++current;
    }

    public synchronized long invalidate() {
        return ++current;
    }

    public synchronized boolean isCurrent(long token) {
        return token == current;
    }
}
