package com.sevis.ordersservice.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "dealer_profiles", uniqueConstraints = @UniqueConstraint(name = "uk_dealer_profiles_dealer", columnNames = "dealer_id"))
@Getter
@Setter
public class DealerProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dealer_id", nullable = false)
    private Long dealerId;

    private String legalName;
    private String addressLine1;
    private String addressLine2;
    private String city;
    private String district;
    private String state;
    private String stateCode;
    private String pincode;
    private String phone;
    private String email;
    private String pan;
    private String gstin;
    private String invoicePrefix;
    private String jobCardPrefix;
    private String courtCity;
    private String authorisedSignatory;
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    protected void touch() {
        this.updatedAt = LocalDateTime.now();
    }
}
