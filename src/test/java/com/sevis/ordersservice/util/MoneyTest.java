package com.sevis.ordersservice.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MoneyTest {

    @Test
    void roundsHalfUpToPaise() {
        assertEquals(1.01, Money.round(1.005));
        assertEquals(2.68, Money.round(2.675));
    }

    @Test
    void multiplyAvoidsBinaryDrift() {
        assertEquals(0.3, Money.add(0.1, 0.2));
        assertEquals(33.33, Money.multiply(3, 11.11));
    }

    @Test
    void gstSplitAddsUpToGrandTotal() {
        double taxable = Money.subtract(Money.add(999.99, 0.01), 100.0);
        double cgst = Money.percent(taxable, 9);
        double sgst = Money.percent(taxable, 9);
        assertEquals(81.0, cgst);
        assertEquals(1062.0, Money.add(taxable, cgst, sgst));
    }

    @Test
    void percentRoundsEachComponent() {
        assertEquals(0.17, Money.percent(1.85, 9));
    }
}
