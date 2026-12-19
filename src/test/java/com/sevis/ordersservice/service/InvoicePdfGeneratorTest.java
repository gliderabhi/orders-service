package com.sevis.ordersservice.service;

import com.sevis.ordersservice.model.Invoice;
import com.sevis.ordersservice.model.InvoiceLineItem;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InvoicePdfGeneratorTest {

    private static String text(byte[] pdf) throws Exception {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(doc);
        }
    }

    @Test
    void emptyInvoicePrintsNoHardcodedBusinessDefaults() throws Exception {
        Invoice inv = new Invoice();
        inv.setInvoiceNumber("X-1");
        String t = text(InvoicePdfGenerator.generate(inv));
        for (String banned : new String[]{"HILL VIEW", "SONI KUMARI", "AAIFP8502G", "1-182KH3Z5", "NEW INDIA", "20-Jharkhand", "ALXPD1799D", "SLEEVE0015", "31/01/2026", "15/03/2026"}) {
            assertFalse(t.contains(banned), banned);
        }
        assertTrue(t.contains("Special Observations"));
    }

    @Test
    void printsEinvoiceGatePassAndIgstLabels() throws Exception {
        Invoice inv = new Invoice();
        inv.setInvoiceNumber("X-2");
        inv.setDealerName("ACME MOTORS");
        inv.setIrn("a".repeat(64));
        inv.setAckNumber("1122334455");
        inv.setAckDate("2026-12-01 10:00:00");
        inv.setGatePassNumber("GP-77");
        inv.setGatePassDate(LocalDate.of(2026, 12, 2));
        inv.setCustomerPoNumber("PO-9");
        inv.setSpecialObservations("handle with care");
        inv.setCustomerName("RAM");
        inv.setCustomerFatherName("SHYAM");
        inv.setCustomerPincode("831001");
        inv.setCustomerState("Maharashtra");
        inv.setCustomerStateCode("27");
        InvoiceLineItem li = new InvoiceLineItem();
        li.setType("PARTS");
        li.setDescription("Part");
        li.setQuantity(1.0);
        li.setRate(1000.0);
        li.setBaseAmount(1000.0);
        li.setDiscountAmount(0.0);
        li.setTaxableAmount(1000.0);
        li.setCgstAmount(0.0);
        li.setSgstAmount(0.0);
        li.setIgstRate(18.0);
        li.setIgstAmount(180.0);
        li.setTotalAmount(1180.0);
        inv.getLineItems().add(li);
        inv.setIgstAmount(180.0);
        inv.setTotalTaxAmount(180.0);
        inv.setGrandTotal(1180.0);
        String t = text(InvoicePdfGenerator.generate(inv));
        assertTrue(t.contains("IRN: " + "a".repeat(64)));
        assertTrue(t.contains("Ack No: 1122334455"));
        assertTrue(t.contains("GP-77"));
        assertTrue(t.contains("02/12/2026"));
        assertTrue(t.contains("S/O SHYAM"));
        assertTrue(t.contains("Maharashtra(27)"));
        assertTrue(t.contains("PO-9"));
        assertTrue(t.contains("handle with care"));
        assertTrue(t.contains("IGST"));
        assertTrue(t.contains("@ 18% IGST on Parts:"));
    }

    @Test
    void keyAccountBadgeNeedsValidGstin() throws Exception {
        Invoice valid = new Invoice();
        valid.setInvoiceNumber("X-3");
        valid.setKeyAccountNumber("KA1");
        valid.setCustomerGstin("27AAPFU0939F1ZV");
        assertTrue(text(InvoicePdfGenerator.generate(valid)).contains("SGST VALID"));
        Invoice invalid = new Invoice();
        invalid.setInvoiceNumber("X-4");
        invalid.setKeyAccountNumber("KA1");
        invalid.setCustomerGstin("27AAPFU0939F1ZW");
        assertFalse(text(InvoicePdfGenerator.generate(invalid)).contains("SGST VALID"));
    }

    @Test
    void sampleMultiInvoiceStillRenders() throws Exception {
        String t = text(InvoicePdfGenerator.generate(InvoicePdfGenerator.createSampleMultiInvoice()));
        assertTrue(t.contains("192,878.8"));
    }
}
