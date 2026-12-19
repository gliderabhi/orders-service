package com.sevis.ordersservice.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "invoice_line_items")
@Getter
@Setter
public class InvoiceLineItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_id", nullable = false)
    private Invoice invoice;

    private Integer lineNumber;
    private String hsnCode;
    private String partNumber;

    @Column(length = 500)
    private String description;

    private String type;   // FREESERVICE, LABOUR, PARTS, REPLACEMENT, INSPECTION
    private String uom;
    @Column(columnDefinition = "decimal(10,3)")
    private Double quantity;
    @Column(columnDefinition = "decimal(14,2)")
    private Double rate;
    @Column(columnDefinition = "decimal(14,2)")
    private Double baseAmount;
    @Column(columnDefinition = "decimal(14,2)")
    private Double discountAmount;
    @Column(columnDefinition = "decimal(14,2)")
    private Double taxableAmount;
    @Column(columnDefinition = "decimal(5,2)")
    private Double cgstRate;
    @Column(columnDefinition = "decimal(14,2)")
    private Double cgstAmount;
    @Column(columnDefinition = "decimal(5,2)")
    private Double sgstRate;
    @Column(columnDefinition = "decimal(14,2)")
    private Double sgstAmount;
    @Column(columnDefinition = "decimal(14,2)")
    private Double totalAmount;
    @Column(columnDefinition = "decimal(5,2)")
    private Double discountPercent;
    @Column(columnDefinition = "decimal(5,2)")
    private Double campaignDiscountPercent;
    @Column(columnDefinition = "decimal(14,2)")
    private Double extraCharge;
    @Column(columnDefinition = "decimal(5,2)")
    private Double insuranceLiabilityPercent;
    private String floatFlag = "N";
    @Column(columnDefinition = "decimal(5,2)")
    private Double igstRate;
    @Column(columnDefinition = "decimal(14,2)")
    private Double igstAmount;
}
