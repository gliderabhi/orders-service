package com.sevis.ordersservice.controller;

import com.sevis.ordersservice.dto.request.AncillaryItemRequest;
import com.sevis.ordersservice.dto.request.BillingUpdateRequest;
import com.sevis.ordersservice.dto.request.CreateJobCardRequest;
import com.sevis.ordersservice.dto.request.LabourItemRequest;
import com.sevis.ordersservice.dto.request.PartItemRequest;
import com.sevis.ordersservice.dto.response.InvoiceDetailResponse;
import com.sevis.ordersservice.dto.response.JobCardDetailResponse;
import com.sevis.ordersservice.dto.response.JobCardSummaryResponse;
import com.sevis.ordersservice.service.InvoiceService;
import com.sevis.ordersservice.service.JobCardService;
import com.sevis.common.security.Caller;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/job-cards")
@RequiredArgsConstructor
public class JobCardController {

    private final JobCardService  jobCardService;
    private final InvoiceService  invoiceService;
    private final com.sevis.ordersservice.service.IdempotencyStore idempotency;

    @GetMapping
    public List<JobCardSummaryResponse> getAll(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to
    ) {
        Caller caller = Caller.current();
        caller.requireWorkshopUser();
        return jobCardService.getAll(caller.scope(), DateParams.parse("from", from), DateParams.parse("to", to));
    }

    @GetMapping("/{id}")
    public ResponseEntity<JobCardDetailResponse> getById(@PathVariable Long id) {
        Caller caller = Caller.current();
        caller.requireWorkshopUser();
        return ResponseEntity.ok(jobCardService.getById(id, caller.scope()));
    }

    @PostMapping
    public ResponseEntity<String> create(
            @Valid @RequestBody CreateJobCardRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idemKey
    ) {
        Caller caller = Caller.current();
        caller.requireManagement();
        final Long tenantId = caller.tenantId();
        try {
            return ResponseEntity.status(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                    .body(idempotency.runJson(tenantId, "job-card-create", idemKey, () -> jobCardService.create(request, tenantId)));
        } catch (com.sevis.ordersservice.service.IdempotencyStore.InFlight e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<JobCardDetailResponse> updateStatus(
            @PathVariable Long id,
            @RequestParam String status
    ) {
        Caller caller = Caller.current();
        caller.requireWorkshopUser();
        String target = status == null ? "" : status.trim().toUpperCase();
        if (caller.isStaff() && ("DELIVERED".equals(target) || "CLOSED".equals(target))) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN, "Only management can deliver or close a job card");
        }
        return ResponseEntity.ok(jobCardService.updateStatus(id, status, caller.scope()));
    }

    // ── Download bill PDF ─────────────────────────────────────────────────────

    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> downloadPdf(@PathVariable Long id) {
        Caller caller = Caller.current();
        caller.requireWorkshopUser();
        byte[] pdf = jobCardService.generatePdf(id, caller.scope());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(
                ContentDisposition.attachment().filename("bill-" + id + ".pdf").build());
        return ResponseEntity.ok().headers(headers).body(pdf);
    }

    @GetMapping("/{id}/proforma")
    public ResponseEntity<byte[]> downloadProforma(@PathVariable Long id) {
        Caller caller = Caller.current();
        caller.requireWorkshopUser();
        byte[] pdf = invoiceService.generateProformaPdf(id, caller.scope());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(
                ContentDisposition.attachment().filename("proforma-" + id + ".pdf").build());
        return ResponseEntity.ok().headers(headers).body(pdf);
    }

    // ── Update payment info ───────────────────────────────────────────────────

    @PatchMapping("/{id}/payment")
    public ResponseEntity<JobCardDetailResponse> updatePayment(
            @PathVariable Long id,
            @RequestParam String paymentType,
            @RequestParam String paymentStatus
    ) {
        Caller caller = Caller.current();
        caller.requireManagement();
        return ResponseEntity.ok(jobCardService.updatePayment(id, paymentType, paymentStatus, caller.scope()));
    }

    // ── Update tax/discount rates ──────────────────────────────────────────────

    @PatchMapping("/{id}/billing")
    public ResponseEntity<JobCardDetailResponse> updateBilling(
            @PathVariable Long id,
            @Valid @RequestBody BillingUpdateRequest req
    ) {
        Caller caller = Caller.current();
        caller.requireManagement();
        return ResponseEntity.ok(jobCardService.updateBilling(id, req, caller.scope()));
    }

    // ── Generate / update invoice from job card ───────────────────────────────

    @PostMapping("/{id}/invoice")
    public ResponseEntity<InvoiceDetailResponse> generateInvoice(@PathVariable Long id) {
        Caller caller = Caller.current();
        caller.requireManagement();
        return ResponseEntity.ok(invoiceService.generateOrUpdateInvoice(id, caller.scope()));
    }

    // ── Labour CRUD ───────────────────────────────────────────────────────────

    @PostMapping("/{id}/labour")
    public ResponseEntity<JobCardDetailResponse> addLabour(
            @PathVariable Long id,
            @Valid @RequestBody LabourItemRequest req
    ) {
        Caller caller = Caller.current();
        caller.requireWorkshopUser();
        return ResponseEntity.ok(jobCardService.addLabour(id, req, caller.scope()));
    }

    @DeleteMapping("/{id}/labour/{labourId}")
    public ResponseEntity<JobCardDetailResponse> deleteLabour(
            @PathVariable Long id, @PathVariable Long labourId
    ) {
        Caller caller = Caller.current();
        caller.requireManagement();
        return ResponseEntity.ok(jobCardService.deleteLabour(id, labourId, caller.scope()));
    }

    // ── Parts CRUD ────────────────────────────────────────────────────────────

    @PostMapping("/{id}/parts")
    public ResponseEntity<JobCardDetailResponse> addPart(
            @PathVariable Long id,
            @Valid @RequestBody PartItemRequest req
    ) {
        Caller caller = Caller.current();
        caller.requireWorkshopUser();
        return ResponseEntity.ok(jobCardService.addPart(id, req, caller.scope()));
    }

    @DeleteMapping("/{id}/parts/{partId}")
    public ResponseEntity<JobCardDetailResponse> deletePart(
            @PathVariable Long id, @PathVariable Long partId
    ) {
        Caller caller = Caller.current();
        caller.requireManagement();
        return ResponseEntity.ok(jobCardService.deletePart(id, partId, caller.scope()));
    }

    // ── Ancillary CRUD ────────────────────────────────────────────────────────

    @PostMapping("/{id}/ancillary")
    public ResponseEntity<JobCardDetailResponse> addAncillary(
            @PathVariable Long id,
            @Valid @RequestBody AncillaryItemRequest req
    ) {
        Caller caller = Caller.current();
        caller.requireWorkshopUser();
        return ResponseEntity.ok(jobCardService.addAncillary(id, req, caller.scope()));
    }

    @DeleteMapping("/{id}/ancillary/{ancId}")
    public ResponseEntity<JobCardDetailResponse> deleteAncillary(
            @PathVariable Long id, @PathVariable Long ancId
    ) {
        Caller caller = Caller.current();
        caller.requireManagement();
        return ResponseEntity.ok(jobCardService.deleteAncillary(id, ancId, caller.scope()));
    }

    private static Long tenant(Long userId) {
        var attrs = org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        if (!(attrs instanceof org.springframework.web.context.request.ServletRequestAttributes sra)) return userId;
        String role = sra.getRequest().getHeader("X-User-Role");
        if ("DEALER".equals(role) || "ADMIN".equals(role)) return userId;
        String h = sra.getRequest().getHeader("X-Dealer-Id");
        try { return h == null || h.isBlank() ? userId : Long.valueOf(h.trim()); } catch (NumberFormatException e) { return userId; }
    }
}
