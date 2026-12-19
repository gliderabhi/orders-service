package com.sevis.ordersservice.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GstinValidatorTest {

    @Test
    void acceptsKnownValidGstins() {
        assertTrue(GstinValidator.isValid("27AAPFU0939F1ZV"));
        assertTrue(GstinValidator.isValid("20AAIFP8502G1ZK"));
        assertTrue(GstinValidator.isValid(" 27aapfu0939f1zv "));
    }

    @Test
    void rejectsBadChecksumFormatAndNull() {
        assertFalse(GstinValidator.isValid("27AAPFU0939F1ZW"));
        assertFalse(GstinValidator.isValid("27AAPFU0939F1Z"));
        assertFalse(GstinValidator.isValid("XXAAPFU0939F1ZV"));
        assertFalse(GstinValidator.isValid(""));
        assertFalse(GstinValidator.isValid(null));
    }

    @Test
    void checksumMatchesLastCharacterAndStateCodeIsExtracted() {
        assertEquals('V', GstinValidator.checksum("27AAPFU0939F1Z"));
        assertEquals("27", GstinValidator.stateCodeOf("27AAPFU0939F1ZV"));
        assertNull(GstinValidator.stateCodeOf("AB"));
        assertNull(GstinValidator.stateCodeOf(null));
    }
}
