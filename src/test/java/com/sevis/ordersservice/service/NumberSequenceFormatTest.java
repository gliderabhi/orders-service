package com.sevis.ordersservice.service;

import com.sevis.ordersservice.repository.NumberSequenceRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class NumberSequenceFormatTest {

    @Test
    void financialYearRollsOverInApril() {
        assertEquals("2627", NumberSequenceService.financialYear(LocalDate.of(2026, 4, 1)));
        assertEquals("2526", NumberSequenceService.financialYear(LocalDate.of(2026, 3, 31)));
    }

    @Test
    void prefixedFormatsMatchDmsPatterns() {
        assertEquals("IIIEKA2627003820", NumberSequenceService.formatPrefixedInvoice("IIIEKA", "2627", 3820));
        assertEquals("JC-HilMot-KP1-2627-002534", NumberSequenceService.formatPrefixedJobCard("JC-HilMot-KP1", "2627", 2534));
    }

    @Test
    void prefixedNumbersUsePerFinancialYearSequence() {
        NumberSequenceRepository repo = mock(NumberSequenceRepository.class);
        when(repo.current(eq(5L), eq("INVP"), eq("2627"))).thenReturn(7L);
        when(repo.current(eq(5L), eq("JCP"), eq("2627"))).thenReturn(12L);
        NumberSequenceService svc = new NumberSequenceService(repo);
        assertEquals("IIIEKA2627000007", svc.nextInvoiceNumber(5L, LocalDate.of(2026, 12, 19), "IIIEKA"));
        assertEquals("JC-X-2627-000012", svc.nextJobCardNumber(5L, LocalDate.of(2026, 12, 19), "JC-X"));
    }

    @Test
    void blankPrefixKeepsLegacyFormat() {
        NumberSequenceRepository repo = mock(NumberSequenceRepository.class);
        when(repo.current(eq(5L), eq("INV"), any())).thenReturn(1L);
        NumberSequenceService svc = new NumberSequenceService(repo);
        assertEquals("INV-2627-00001", svc.nextInvoiceNumber(5L, LocalDate.of(2026, 12, 19), " "));
    }
}
