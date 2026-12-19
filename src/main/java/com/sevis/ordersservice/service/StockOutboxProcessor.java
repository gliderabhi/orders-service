package com.sevis.ordersservice.service;

import com.sevis.ordersservice.model.StockOutbox;
import com.sevis.ordersservice.repository.StockOutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class StockOutboxProcessor {

    private static final int MAX_ATTEMPTS = 20;

    private final StockOutboxRepository outbox;
    private final StockClient stockClient;

    @Scheduled(fixedDelay = 30000, initialDelay = 60000)
    public void drain() {
        for (StockOutbox row : outbox.findDue(LocalDateTime.now(), PageRequest.of(0, 50))) {
            try {
                stockClient.restore(row.getDealerId(), row.getSku(), row.getQuantity(), row.getRefKey());
                row.setStatus("DONE");
                row.setLastError(null);
            } catch (Exception e) {
                row.setAttempts(row.getAttempts() + 1);
                String msg = e.getMessage();
                row.setLastError(msg != null && msg.length() > 480 ? msg.substring(0, 480) : msg);
                if (row.getAttempts() >= MAX_ATTEMPTS) {
                    row.setStatus("FAILED");
                    log.error("Stock outbox row {} gave up after {} attempts sku={} qty={} ref={}", row.getId(), row.getAttempts(), row.getSku(), row.getQuantity(), row.getRefKey());
                } else {
                    row.setNextAttemptAt(LocalDateTime.now().plusSeconds(Math.min(3600L, 30L * (1L << Math.min(row.getAttempts(), 7)))));
                }
            }
            outbox.save(row);
        }
    }
}
