package com.sevis.ordersservice.dto.request;

import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CancelInvoiceRequest {

    @Size(max = 500)
    private String reason;
}
