package com.sevis.ordersservice.controller;

import com.sevis.common.security.Caller;
import com.sevis.ordersservice.dto.request.CancelInvoiceRequest;
import com.sevis.ordersservice.dto.request.InvoiceDetailsUpdateRequest;
import com.sevis.ordersservice.dto.request.PaymentRequest;
import com.sevis.ordersservice.dto.response.InvoiceDetailResponse;
import com.sevis.ordersservice.dto.response.OutstandingResponse;
import com.sevis.ordersservice.model.Payment;
import jakarta.validation.Valid;
import com.sevis.ordersservice.service.InvoiceService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/invoices")
@RequiredArgsConstructor
public class InvoiceController {

    private final InvoiceService invoiceService;

    @GetMapping
    public List<InvoiceDetailResponse> getAll(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        Caller caller = Caller.current();
        caller.requireWorkshopUser();
        return invoiceService.getAll(caller.scope(), DateParams.parse("from", from), DateParams.parse("to", to));
    }

    @PostMapping("/upload")
    public ResponseEntity<InvoiceDetailResponse> upload(
            @RequestBody byte[] pdfBytes) {
        Caller caller = Caller.current();
        caller.requireManagement();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(invoiceService.uploadPdf(pdfBytes, caller.tenantId()));
    }

    @GetMapping("/outstanding")
    public OutstandingResponse outstanding() {
        Caller caller = Caller.current();
        caller.requireManagement();
        return invoiceService.outstanding(caller.scope());
    }

    @PostMapping("/{id}/payments")
    public InvoiceDetailResponse addPayment(@PathVariable Long id, @Valid @RequestBody PaymentRequest req) {
        Caller caller = Caller.current();
        caller.requireManagement();
        return invoiceService.recordPayment(id, req.getAmount(), req.getMode(), req.getReference(), caller.scope());
    }

    @GetMapping("/{id}/payments")
    public List<Payment> payments(@PathVariable Long id) {
        Caller caller = Caller.current();
        caller.requireManagement();
        return invoiceService.payments(id, caller.scope());
    }

    @PostMapping("/{id}/cancel")
    public InvoiceDetailResponse cancel(@PathVariable Long id, @Valid @RequestBody(required = false) CancelInvoiceRequest req) {
        Caller caller = Caller.current();
        caller.requireManagement();
        return invoiceService.cancel(id, req != null ? req.getReason() : null, caller.scope());
    }

    @PatchMapping("/{id}/details")
    public InvoiceDetailResponse updateDetails(@PathVariable Long id, @RequestBody InvoiceDetailsUpdateRequest req) {
        Caller caller = Caller.current();
        caller.requireManagement();
        return invoiceService.updateDetails(id, req, caller.scope());
    }

    @GetMapping("/job-card/{jobCardId}")
    public List<InvoiceDetailResponse> getByJobCard(@PathVariable Long jobCardId) {
        Caller caller = Caller.current();
        caller.requireWorkshopUser();
        return invoiceService.getByJobCard(jobCardId, caller.scope());
    }

    @GetMapping("/{id}")
    public InvoiceDetailResponse getById(@PathVariable Long id) {
        Caller caller = Caller.current();
        caller.requireWorkshopUser();
        return invoiceService.getById(id, caller.scope());
    }

    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> downloadPdf(@PathVariable Long id) {
        Caller caller = Caller.current();
        caller.requireWorkshopUser();
        byte[] pdf = invoiceService.generatePdf(id, caller.scope());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(
                ContentDisposition.attachment().filename("invoice-" + id + ".pdf").build());
        return ResponseEntity.ok().headers(headers).body(pdf);
    }

    @GetMapping("/test-multi/pdf")
    public ResponseEntity<byte[]> testMultiPdf(@RequestParam(defaultValue = "individual") String type) throws java.io.IOException {
        if (!Caller.current().isAdmin()) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        com.sevis.ordersservice.model.Invoice inv = com.sevis.ordersservice.service.InvoicePdfGenerator.createSampleMultiInvoice("company".equalsIgnoreCase(type));
        byte[] pdf = com.sevis.ordersservice.service.InvoicePdfGenerator.generate(inv);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(
                ContentDisposition.inline().filename("consolidated-multi-sample.pdf").build());
        return ResponseEntity.ok().headers(headers).body(pdf);
    }
}
