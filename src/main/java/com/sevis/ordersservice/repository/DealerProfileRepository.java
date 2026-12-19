package com.sevis.ordersservice.repository;

import com.sevis.ordersservice.model.DealerProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DealerProfileRepository extends JpaRepository<DealerProfile, Long> {
    Optional<DealerProfile> findByDealerId(Long dealerId);
}
