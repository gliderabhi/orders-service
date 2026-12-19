package com.sevis.ordersservice.repository;

import com.sevis.ordersservice.model.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    List<Payment> findByInvoiceIdOrderByPaidAtAsc(Long invoiceId);

    @Query("SELECT p.invoiceId, COALESCE(SUM(p.amount), 0) FROM Payment p WHERE p.invoiceId IN :ids GROUP BY p.invoiceId")
    List<Object[]> sumByInvoiceIds(@Param("ids") Collection<Long> ids);

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p WHERE p.invoiceId = :invoiceId")
    double sumByInvoiceId(@Param("invoiceId") Long invoiceId);
}
