package com.sevis.ordersservice.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "vehicles", uniqueConstraints = @UniqueConstraint(name = "uk_vehicles_dealer_reg", columnNames = {"dealer_id", "reg_number"}))
@Getter
@Setter
public class Vehicle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dealer_id")
    private Long dealerId;

    @Column(nullable = false)
    private String regNumber;

    private String make;

    private String model;

    private String variant;
    private Integer year;
    private String chassisNo;
    private String engineNo;
    private String color;
    private String fuelType;  // PETROL, DIESEL, CNG, ELECTRIC, HYBRID
    private String insuranceCompany;
    private String insuranceType;
    private java.time.LocalDate insuranceExpiryDate;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id")
    private Customer customer;
}
