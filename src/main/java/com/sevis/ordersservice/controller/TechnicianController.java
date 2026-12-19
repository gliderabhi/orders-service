package com.sevis.ordersservice.controller;

import com.sevis.common.security.Caller;
import com.sevis.ordersservice.dto.request.TechnicianRequest;
import com.sevis.ordersservice.dto.response.TechnicianResponse;
import com.sevis.ordersservice.service.TechnicianService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/technicians")
@RequiredArgsConstructor
public class TechnicianController {

    private final TechnicianService technicianService;

    @GetMapping
    public List<TechnicianResponse> getAll() {
        return technicianService.list(Caller.current(), false).stream().map(TechnicianResponse::of).toList();
    }

    @GetMapping("/active")
    public List<TechnicianResponse> getActive() {
        return technicianService.list(Caller.current(), true).stream().map(TechnicianResponse::of).toList();
    }

    /**
     * Create technician + initial assignment for the caller's dealer.
     * Dedup logic: if name + PAN matches OR name + Aadhaar matches an existing
     * technician, reuse that record and open a new assignment instead of duplicating.
     */
    @PostMapping
    public ResponseEntity<TechnicianResponse> create(@RequestBody TechnicianRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(TechnicianResponse.of(technicianService.create(Caller.current(), req)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<TechnicianResponse> update(@PathVariable Long id, @RequestBody TechnicianRequest req) {
        return ResponseEntity.ok(TechnicianResponse.of(technicianService.update(Caller.current(), id, req)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivate(@PathVariable Long id) {
        technicianService.deactivate(Caller.current(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/reassign")
    public ResponseEntity<TechnicianResponse> reassign(@PathVariable Long id, @RequestBody Map<String, Object> req) {
        Object dealerId = req.get("dealerId");
        return ResponseEntity.ok(TechnicianResponse.of(technicianService.reassign(
                Caller.current(), id, (String) req.get("specialisation"),
                dealerId != null ? Long.parseLong(dealerId.toString()) : null)));
    }
}
