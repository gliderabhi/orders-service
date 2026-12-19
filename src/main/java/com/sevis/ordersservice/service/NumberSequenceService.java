package com.sevis.ordersservice.service;

import com.sevis.ordersservice.repository.NumberSequenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

@Service
@RequiredArgsConstructor
public class NumberSequenceService {

    private final NumberSequenceRepository repository;

    @Transactional(propagation = Propagation.MANDATORY)
    public long next(Long dealerId, String docType, String period) {
        Long dealer = dealerId != null ? dealerId : 0L;
        repository.bump(dealer, docType, period);
        return repository.current(dealer, docType, period);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String nextJobCardNumber(Long dealerId, LocalDate date) {
        String day = date.format(DateTimeFormatter.BASIC_ISO_DATE);
        return String.format("JC-%s-%04d", day, next(dealerId, "JC", day));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String nextInvoiceNumber(Long dealerId, LocalDate date) {
        int startYear = date.getMonthValue() >= 4 ? date.getYear() : date.getYear() - 1;
        String fy = String.format("%02d%02d", startYear % 100, (startYear + 1) % 100);
        return String.format("INV-%s-%05d", fy, next(dealerId, "INV", fy));
    }
}
