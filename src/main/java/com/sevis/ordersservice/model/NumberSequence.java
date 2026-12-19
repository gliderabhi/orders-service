package com.sevis.ordersservice.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "number_sequences", uniqueConstraints = @UniqueConstraint(name = "uk_number_sequences", columnNames = {"dealer_id", "doc_type", "period"}))
@Getter
@Setter
public class NumberSequence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dealer_id", nullable = false)
    private Long dealerId;

    @Column(name = "doc_type", nullable = false, length = 20)
    private String docType;

    @Column(nullable = false, length = 20)
    private String period;

    @Column(name = "next_val", nullable = false)
    private long nextVal;
}
