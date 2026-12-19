package com.sevis.ordersservice.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AncillaryItemRequest {

    @NotBlank(message = "Description is required")
    @Size(max = 255, message = "Description is too long")
    private String description;

    @Min(value = 0, message = "Amount cannot be negative")
    @DecimalMax(value = "100000000", message = "Amount is too large")
    private double amount;
}
