package com.sevis.ordersservice.dto.response;

import java.time.LocalDate;
import java.util.List;

public record OutstandingResponse(double totalOutstanding, int invoiceCount, List<Item> items) {

    public record Item(Long invoiceId, String invoiceNumber, Long jobCardId, String customerName, String customerPhone,
                       String vehicleRegNo, LocalDate invoiceDate, double grandTotal, double paid, double balance, long ageDays) {}
}
