package com.sevis.ordersservice.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PartItemRequest {

    @NotBlank(message = "Part number is required")
    @Size(max = 100, message = "Part number is too long")
    private String partNumber;

    @NotBlank(message = "Part description is required")
    @Size(max = 255, message = "Description is too long")
    private String description;

    @Size(max = 30)
    private String partType = "OEM";

    @Min(value = 1, message = "Quantity must be at least 1")
    @Max(value = 100000, message = "Quantity is too large")
    private int quantity = 1;

    @Min(value = 0, message = "Unit price cannot be negative")
    @DecimalMax(value = "100000000", message = "Unit price is too large")
    private double unitPrice;

    @Min(0) @Max(100)
    private Double discountPercent;
    @Min(0) @Max(100)
    private Double campaignDiscountPercent;
    @Min(0)
    private Double extraCharge;
    @Min(0) @Max(100)
    private Double insuranceLiabilityPercent;
    @Size(max = 1)
    private String floatFlag;
}
