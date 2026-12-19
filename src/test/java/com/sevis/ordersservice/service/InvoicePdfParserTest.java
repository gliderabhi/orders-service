package com.sevis.ordersservice.service;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InvoicePdfParserTest {

    @Test
    void tataDmsTableKeepsHsnPartNumberAndJobCodeSeparate() throws Exception {
        String text = new String(getClass().getResourceAsStream("/invoice/tata_dms_text.txt").readAllBytes(), StandardCharsets.UTF_8);
        var parsed = InvoicePdfParser.parseText(text);
        var items = parsed.lineItems();
        assertEquals(3, items.size());

        var part = items.get(0);
        assertEquals("8708.99.00", part.hsnCode());
        assertEquals("SLEEVE0015", part.partNumber());
        assertEquals("PR. PIPE JOINT", part.description());
        assertEquals("PARTS", part.type());
        assertEquals(84.75, part.taxableAmount(), 0.001);
        assertEquals(100.00, part.totalAmount(), 0.001);

        var l1 = items.get(1);
        assertEquals("998714", l1.hsnCode());
        assertEquals("420014", l1.partNumber());
        assertEquals("LABOUR", l1.type());
        assertEquals(472.00, l1.totalAmount(), 0.001);

        var l2 = items.get(2);
        assertEquals("998714", l2.hsnCode());
        assertEquals("420002", l2.partNumber());
        assertEquals(354.00, l2.totalAmount(), 0.001);
    }
}
