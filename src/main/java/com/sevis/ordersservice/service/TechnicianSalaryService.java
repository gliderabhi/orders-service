package com.sevis.ordersservice.service;

import com.sevis.common.security.Caller;
import com.sevis.ordersservice.model.Technician;
import com.sevis.ordersservice.model.TechnicianSalary;
import com.sevis.ordersservice.repository.DealerTechnicianAssignmentRepository;
import com.sevis.ordersservice.repository.TechnicianRepository;
import com.sevis.ordersservice.repository.TechnicianSalaryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class TechnicianSalaryService {

    static final String[] READ_ROLES = {"DEALER", "OWNER", "GM", "MANAGER"};
    static final String[] WRITE_ROLES = {"DEALER", "OWNER", "GM"};

    private final TechnicianSalaryRepository salaryRepository;
    private final TechnicianRepository technicianRepository;
    private final DealerTechnicianAssignmentRepository assignmentRepository;

    @Transactional(readOnly = true)
    public List<TechnicianSalary> byTechnician(Caller caller, Long technicianId) {
        caller.requireRole(READ_ROLES);
        requireTechnicianOwned(caller, technicianId);
        return salaryRepository.findByTechnicianIdOrderByYearDescMonthDesc(technicianId);
    }

    @Transactional(readOnly = true)
    public List<TechnicianSalary> byMonthYear(Caller caller, int month, int year) {
        caller.requireRole(READ_ROLES);
        Long scope = caller.scope();
        return scope == null
                ? salaryRepository.findByMonthAndYearOrderByTechnicianId(month, year)
                : salaryRepository.findByMonthAndYearForDealer(month, year, scope);
    }

    @Transactional
    public TechnicianSalary upsert(Caller caller, Long technicianId, int month, int year,
                                   double baseSalary, double bonus, double deductions, String notes) {
        caller.requireRole(WRITE_ROLES);
        if (technicianId == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "technicianId is required");
        if (month < 1 || month > 12 || year < 2000 || year > 2100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid month/year");
        }
        if (baseSalary < 0 || bonus < 0 || deductions < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Amounts cannot be negative");
        }
        Technician t = technicianRepository.findById(technicianId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Technician not found"));
        requireTechnicianOwned(caller, technicianId);

        TechnicianSalary s = salaryRepository
                .findByTechnicianIdAndMonthAndYear(technicianId, month, year)
                .orElseGet(TechnicianSalary::new);
        s.setTechnician(t);
        s.setMonth(month);
        s.setYear(year);
        s.setBaseSalary(baseSalary);
        s.setBonus(bonus);
        s.setDeductions(deductions);
        s.setNetPay(baseSalary + bonus - deductions);
        s.setNotes(notes);
        if (s.getStatus() == null) s.setStatus("PENDING");
        return salaryRepository.save(s);
    }

    @Transactional
    public TechnicianSalary markPaid(Caller caller, Long id) {
        caller.requireRole(WRITE_ROLES);
        TechnicianSalary s = findOwned(caller, id);
        s.setStatus("PAID");
        s.setPaidDate(LocalDate.now());
        return salaryRepository.save(s);
    }

    @Transactional
    public void delete(Caller caller, Long id) {
        caller.requireRole(WRITE_ROLES);
        salaryRepository.delete(findOwned(caller, id));
    }

    private TechnicianSalary findOwned(Caller caller, Long id) {
        TechnicianSalary s = salaryRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Salary record not found"));
        requireTechnicianOwned(caller, s.getTechnician().getId());
        return s;
    }

    private void requireTechnicianOwned(Caller caller, Long technicianId) {
        Long scope = caller.scope();
        if (scope != null && !assignmentRepository.existsByTechnicianIdAndDealerId(technicianId, scope)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }
    }
}
