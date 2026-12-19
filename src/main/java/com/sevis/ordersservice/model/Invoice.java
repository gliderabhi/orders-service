package com.sevis.ordersservice.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "invoices", uniqueConstraints = @UniqueConstraint(name = "uk_invoices_dealer_number", columnNames = {"dealer_id", "invoice_number"}))
@Getter
@Setter
public class Invoice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String invoiceNumber;

    private LocalDate invoiceDate;

    // ManyToOne keeps it flexible — multiple invoices per job card possible in future
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "job_card_id")
    private JobCard jobCard;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id")
    private Customer customer;

    private Long dealerId;

    @Column(nullable = false)
    private String status = "ACTIVE";

    private LocalDateTime cancelledAt;

    @Column(length = 500)
    private String cancelReason;
    private String dealerGstin;
    private String dealerPan;
    private String dealerName;

    private String serviceType;
    private String paymentMethod;
    private String originalJobCardNumber;   // job card number from the PDF/DMS
    private LocalDate jobCardDate;
    private String vehicleRegNo;
    private String chassisNo;
    private Integer kms;
    private String placeOfSupply;
    private String preparedBy;
    private String customerGstin;
    private String customerPan;
    private String accountCode;
    private String insuranceCompany;
    private String insuranceType;
    private String insuranceExpiryDate;
    private String nextServiceDate;
    private String warrantyExpired;
    private String customerName;
    private String customerFatherName;
    @Column(length = 500)
    private String customerAddress;
    @Column(length = 500)
    private String customerBillingAddress;
    private String customerPincode;
    private String customerState;
    private String customerStateCode;
    private String customerType;
    private String keyAccountNumber;
    private String customerPhone;
    @Column(length = 500)
    private String dealerAddress;
    private String dealerStateCode;
    private String courtCity;
    private String customerPoNumber;
    private LocalDate customerPoDate;
    @Column(columnDefinition = "TEXT")
    private String specialObservations;
    private String gatePassNumber;
    private LocalDate gatePassDate;
    private String irn;
    private String ackNumber;
    private String ackDate;
    @Column(columnDefinition = "TEXT")
    private String signedQr;

    @Column(columnDefinition = "decimal(14,2)")
    private Double partsNetTaxableAmount;
    @Column(columnDefinition = "decimal(14,2)")
    private Double labourTaxableAmount;
    @Column(columnDefinition = "decimal(14,2)")
    private Double totalTaxAmount;
    @Column(columnDefinition = "decimal(14,2)")
    private Double cgstAmount;
    @Column(columnDefinition = "decimal(14,2)")
    private Double sgstAmount;
    @Column(columnDefinition = "decimal(14,2)")
    private Double igstAmount;
    @Column(columnDefinition = "decimal(14,2)")
    private Double grandTotal;
    @Column(columnDefinition = "decimal(14,2)")
    private Double adjustments;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<InvoiceLineItem> lineItems = new ArrayList<>();

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
