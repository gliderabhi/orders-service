package com.sevis.ordersservice.controller;

import com.sevis.common.security.Caller;
import com.sevis.ordersservice.dto.response.AuditSummaryResponse;
import com.sevis.ordersservice.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/audit")
@RequiredArgsConstructor
public class AuditController {

    private final AuditService auditService;

    @GetMapping("/summary")
    public AuditSummaryResponse getSummary() {
        Caller caller = Caller.current();
        caller.requireManagement();
        return auditService.getSummary(caller.scope());
    }
}
