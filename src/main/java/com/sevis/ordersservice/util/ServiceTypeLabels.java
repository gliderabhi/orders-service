package com.sevis.ordersservice.util;

import java.util.Map;

public final class ServiceTypeLabels {

    private static final Map<String, String> LABELS = Map.of(
            "PERIODIC_SERVICE", "Paid Service",
            "RUNNING_REPAIR", "Paid Service",
            "BODYWORK", "Body Work",
            "ACCIDENTAL", "Accidental",
            "WARRANTY", "Warranty",
            "INSPECTION", "Inspection");

    private ServiceTypeLabels() {}

    public static boolean isEnum(String value) {
        return value != null && LABELS.containsKey(value.trim().toUpperCase().replace(' ', '_')) && value.trim().equals(value.trim().toUpperCase());
    }

    public static String label(String value) {
        if (value == null || value.isBlank()) return "";
        String v = value.trim();
        return isEnum(v) ? LABELS.get(v.toUpperCase().replace(' ', '_')) : v;
    }
}
