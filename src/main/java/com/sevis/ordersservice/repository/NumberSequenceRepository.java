package com.sevis.ordersservice.repository;

import com.sevis.ordersservice.model.NumberSequence;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NumberSequenceRepository extends JpaRepository<NumberSequence, Long> {

    @Modifying
    @Query(value = "INSERT INTO number_sequences (dealer_id, doc_type, period, next_val) VALUES (:dealerId, :docType, :period, 1) " +
            "ON DUPLICATE KEY UPDATE next_val = next_val + 1", nativeQuery = true)
    int bump(@Param("dealerId") Long dealerId, @Param("docType") String docType, @Param("period") String period);

    @Query(value = "SELECT next_val FROM number_sequences WHERE dealer_id = :dealerId AND doc_type = :docType AND period = :period", nativeQuery = true)
    long current(@Param("dealerId") Long dealerId, @Param("docType") String docType, @Param("period") String period);
}
