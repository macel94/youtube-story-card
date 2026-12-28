package com.belacca.storylink;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RequestGateTest {
    @Test
    public void newRequestSupersedesPreviousToken() {
        RequestGate gate = new RequestGate();
        long first = gate.begin();
        assertTrue(gate.isCurrent(first));

        long second = gate.begin();
        assertFalse(gate.isCurrent(first));
        assertTrue(gate.isCurrent(second));
    }

    @Test
    public void editInvalidationSupersedesInFlightAndCompletedResults() {
        RequestGate gate = new RequestGate();
        long inFlight = gate.begin();
        long editToken = gate.invalidate();
        assertFalse(gate.isCurrent(inFlight));
        assertFalse(gate.isCurrent(editToken));

        long next = gate.begin();
        assertTrue(gate.isCurrent(next));
        assertFalse(gate.isCurrent(editToken));
    }
}
