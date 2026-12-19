package com.sevis.ordersservice.util;

import java.util.regex.Pattern;

public final class GstinValidator {

    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final Pattern FORMAT = Pattern.compile("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$");

    private GstinValidator() {}

    public static boolean isValid(String gstin) {
        if (gstin == null) return false;
        String g = gstin.trim().toUpperCase();
        if (!FORMAT.matcher(g).matches()) return false;
        return checksum(g.substring(0, 14)) == g.charAt(14);
    }

    public static char checksum(String first14) {
        int sum = 0;
        for (int i = 0; i < first14.length(); i++) {
            int v = ALPHABET.indexOf(first14.charAt(i));
            int product = v * (i % 2 == 0 ? 1 : 2);
            sum += product / 36 + product % 36;
        }
        return ALPHABET.charAt((36 - sum % 36) % 36);
    }

    public static String stateCodeOf(String gstin) {
        if (gstin == null) return null;
        String g = gstin.trim();
        return g.length() >= 2 && Character.isDigit(g.charAt(0)) && Character.isDigit(g.charAt(1)) ? g.substring(0, 2) : null;
    }
}
