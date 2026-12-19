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

    public static String financialYear(LocalDate date) {
        int startYear = date.getMonthValue() >= 4 ? date.getYear() : date.getYear() - 1;
        return String.format("%02d%02d", startYear % 100, (startYear + 1) % 100);
    }

    public static String formatPrefixedInvoice(String prefix, String fy, long seq) {
        return String.format("%s%s%06d", prefix, fy, seq);
    }

    public static String formatPrefixedJobCard(String prefix, String fy, long seq) {
        return String.format("%s-%s-%06d", prefix, fy, seq);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String nextJobCardNumber(Long dealerId, LocalDate date, String prefix) {
        if (prefix == null || prefix.isBlank()) return nextJobCardNumber(dealerId, date);
        String fy = financialYear(date);
        return formatPrefixedJobCard(prefix.trim(), fy, next(dealerId, "JCP", fy));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String nextInvoiceNumber(Long dealerId, LocalDate date, String prefix) {
        if (prefix == null || prefix.isBlank()) return nextInvoiceNumber(dealerId, date);
        String fy = financialYear(date);
        return formatPrefixedInvoice(prefix.trim(), fy, next(dealerId, "INVP", fy));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String nextJobCardNumber(Long dealerId, LocalDate date) {
        String day = date.format(DateTimeFormatter.BASIC_ISO_DATE);
        return String.format("JC-%s-%04d", day, next(dealerId, "JC", day));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String nextInvoiceNumber(Long dealerId, LocalDate date) {
        String fy = financialYear(date);
        return String.format("INV-%s-%05d", fy, next(dealerId, "INV", fy));
    }
}
