package com.sevis.ordersservice.controller;

import com.sevis.common.security.Caller;
import com.sevis.ordersservice.model.TechnicianSalary;
import com.sevis.ordersservice.service.TechnicianSalaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/technician-salaries")
@RequiredArgsConstructor
public class TechnicianSalaryController {

    private final TechnicianSalaryService salaryService;

    record SalaryRequest(
            Long technicianId, int month, int year,
            double baseSalary, double bonus, double deductions,
            String notes
    ) {}

    record SalaryResponse(
            Long id, Long technicianId, String technicianName,
            int month, int year,
            double baseSalary, double bonus, double deductions, double netPay,
            String status, String paidDate, String notes
    ) {}

    private SalaryResponse toResponse(TechnicianSalary s) {
        return new SalaryResponse(
                s.getId(), s.getTechnician().getId(), s.getTechnician().getName(),
                s.getMonth(), s.getYear(),
                s.getBaseSalary(), s.getBonus(), s.getDeductions(), s.getNetPay(),
                s.getStatus(),
                s.getPaidDate() != null ? s.getPaidDate().toString() : null,
                s.getNotes()
        );
    }

    /** All salary records for a technician */
    @GetMapping("/technician/{technicianId}")
    public List<SalaryResponse> getByTechnician(@PathVariable Long technicianId) {
        return salaryService.byTechnician(Caller.current(), technicianId).stream().map(this::toResponse).toList();
    }

    /** All salary records for a given month/year (payroll view) */
    @GetMapping
    public List<SalaryResponse> getByMonthYear(@RequestParam int month, @RequestParam int year) {
        return salaryService.byMonthYear(Caller.current(), month, year).stream().map(this::toResponse).toList();
    }

    /** Create or update salary record for a technician+month */
    @PostMapping
    public ResponseEntity<SalaryResponse> upsert(@RequestBody SalaryRequest req) {
        TechnicianSalary s = salaryService.upsert(Caller.current(), req.technicianId(), req.month(), req.year(),
                req.baseSalary(), req.bonus(), req.deductions(), req.notes());
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(s));
    }

    /** Mark salary as paid */
    @PatchMapping("/{id}/pay")
    public ResponseEntity<SalaryResponse> markPaid(@PathVariable Long id) {
        return ResponseEntity.ok(toResponse(salaryService.markPaid(Caller.current(), id)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        salaryService.delete(Caller.current(), id);
        return ResponseEntity.noContent().build();
    }
}
