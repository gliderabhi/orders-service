package com.sevis.ordersservice.dto.request;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class InvoiceDetailsUpdateRequest {
    private String gatePassNumber;
    private String gatePassDate;
    private String irn;
    private String ackNumber;
    private String ackDate;
    private String signedQr;
}
