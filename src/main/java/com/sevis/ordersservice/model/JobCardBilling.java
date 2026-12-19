package com.sevis.ordersservice.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "job_card_billing")
@Getter
@Setter
public class JobCardBilling {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "job_card_id", nullable = false)
    private JobCard jobCard;

    @Column(columnDefinition = "decimal(14,2)")
    private double labourTotal;
    @Column(columnDefinition = "decimal(14,2)")
    private double partsTotal;
    @Column(columnDefinition = "decimal(14,2)")
    private double ancillaryTotal;
    @Column(columnDefinition = "decimal(14,2)")
    private double subTotal;
    @Column(columnDefinition = "decimal(14,2)")
    private double discount;
    @Column(columnDefinition = "decimal(14,2)")
    private double taxableAmount;

    @Column(columnDefinition = "decimal(5,2)")
    private double cgstRate;
    @Column(columnDefinition = "decimal(14,2)")
    private double cgstAmount;
    @Column(columnDefinition = "decimal(5,2)")
    private double sgstRate;
    @Column(columnDefinition = "decimal(14,2)")
    private double sgstAmount;
    @Column(columnDefinition = "decimal(5,2)")
    private double igstRate;
    @Column(columnDefinition = "decimal(14,2)")
    private double igstAmount;

    @Column(columnDefinition = "decimal(14,2)")
    private double grandTotal;
    @Column(columnDefinition = "decimal(14,2)")
    private double advanceAmount;
    @Column(columnDefinition = "decimal(14,2)")
    private double balanceDue;

    private String paymentType   = "CASH";     // CASH, CARD, UPI, ONLINE, CHEQUE, CREDIT
    private String paymentStatus = "PENDING";  // PENDING, PAID
}
