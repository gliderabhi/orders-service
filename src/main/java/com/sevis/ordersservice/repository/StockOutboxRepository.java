package com.sevis.ordersservice.repository;

import com.sevis.ordersservice.model.StockOutbox;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface StockOutboxRepository extends JpaRepository<StockOutbox, Long> {

    @Query("SELECT o FROM StockOutbox o WHERE o.status = 'PENDING' AND o.nextAttemptAt <= :now ORDER BY o.id")
    List<StockOutbox> findDue(@Param("now") LocalDateTime now, Pageable page);
}
