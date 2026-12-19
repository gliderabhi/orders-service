package com.sevis.ordersservice.dto.response;

import java.util.List;

public record VehicleHistoryEntry(
        Long id,
        String jobCardNumber,
        String dealerName,
        boolean ownDealer,
        String serviceType,
        String status,
        String dateIn,
        int kmIn,
        String complaint,
        List<String> workDone,
        Double grandTotal) {
}
