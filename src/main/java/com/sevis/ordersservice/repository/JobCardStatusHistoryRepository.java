package com.sevis.ordersservice.repository;

import com.sevis.ordersservice.model.JobCardStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface JobCardStatusHistoryRepository extends JpaRepository<JobCardStatusHistory, Long> {
    List<JobCardStatusHistory> findByJobCardIdOrderByChangedAtAsc(Long jobCardId);
}
