package com.sevis.ordersservice.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "job_card_parts")
@Getter
@Setter
public class JobCardPart {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "job_card_id", nullable = false)
    private JobCard jobCard;

    @Column(nullable = false)
    private String partNumber;

    @Column(nullable = false)
    private String description;

    private String partType = "OEM";  // OEM, AM, DEALER_SUPPLY

    @Column(columnDefinition = "decimal(10,3)")
    private double quantity = 1.0;
    @Column(columnDefinition = "decimal(14,2)")
    private double unitPrice;
    @Column(columnDefinition = "decimal(14,2)")
    private double totalPrice;

    private String hsnCode;
    private String uom = "Each";
    @Column(columnDefinition = "decimal(5,2)")
    private Double cgstRate;
    @Column(columnDefinition = "decimal(5,2)")
    private Double sgstRate;
    @Column(columnDefinition = "decimal(5,2)")
    private Double discountPercent;
    @Column(columnDefinition = "decimal(5,2)")
    private Double campaignDiscountPercent;
    @Column(columnDefinition = "decimal(14,2)")
    private Double extraCharge;
    @Column(columnDefinition = "decimal(5,2)")
    private Double insuranceLiabilityPercent;
    private String floatFlag = "N";

    @Column(name = "stock_ref_key", length = 64)
    private String stockRefKey;
}
