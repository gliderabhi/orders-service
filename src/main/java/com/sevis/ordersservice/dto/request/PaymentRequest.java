package com.sevis.ordersservice.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PaymentRequest {

    @DecimalMin(value = "0.01", message = "Amount must be greater than 0")
    @DecimalMax(value = "1000000000", message = "Amount is too large")
    private double amount;

    @Size(max = 20)
    private String mode = "CASH";

    @Size(max = 100)
    private String reference;
}
