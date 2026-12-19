package com.sevis.ordersservice.service;

import com.sevis.common.security.Caller;
import com.sevis.ordersservice.model.Technician;
import com.sevis.ordersservice.model.TechnicianSalary;
import com.sevis.ordersservice.repository.DealerTechnicianAssignmentRepository;
import com.sevis.ordersservice.repository.TechnicianRepository;
import com.sevis.ordersservice.repository.TechnicianSalaryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TechnicianSalaryServiceTest {

    @Mock private TechnicianSalaryRepository salaryRepository;
    @Mock private TechnicianRepository technicianRepository;
    @Mock private DealerTechnicianAssignmentRepository assignmentRepository;
    @InjectMocks private TechnicianSalaryService service;

    private final Caller dealer10 = new Caller(10L, "DEALER", 10L, "");
    private final Caller dealer20 = new Caller(20L, "DEALER", 20L, "");
    private final Caller admin = new Caller(1L, "ADMIN", null, "");

    private Technician tech;
    private TechnicianSalary salary;

    @BeforeEach
    void setUp() {
        tech = new Technician();
        tech.setId(5L);
        tech.setName("Ravi");
        salary = new TechnicianSalary();
        salary.setId(3L);
        salary.setTechnician(tech);
        lenient().when(technicianRepository.findById(5L)).thenReturn(Optional.of(tech));
        lenient().when(salaryRepository.findById(3L)).thenReturn(Optional.of(salary));
        lenient().when(salaryRepository.save(any(TechnicianSalary.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(assignmentRepository.existsByTechnicianIdAndDealerId(5L, 10L)).thenReturn(true);
    }

    private static int statusOf(org.junit.jupiter.api.function.Executable call) {
        return assertThrows(ResponseStatusException.class, call).getStatusCode().value();
    }

    @Test
    void readMatrix() {
        for (String role : List.of("DEALER", "OWNER", "GM", "MANAGER")) {
            assertDoesNotThrow(() -> service.byMonthYear(new Caller(10L, role, 10L, ""), 10, 2026), role);
        }
        for (String role : List.of("SERVICE_ADVISOR", "SUPERVISOR", "SENIOR_TECHNICIAN", "TECHNICIAN", "HELPER", "USER")) {
            assertEquals(403, statusOf(() -> service.byMonthYear(new Caller(10L, role, 10L, ""), 10, 2026)), role);
            assertEquals(403, statusOf(() -> service.byTechnician(new Caller(10L, role, 10L, ""), 5L)), role);
        }
    }

    @Test
    void writeMatrixExcludesManagerAndBelow() {
        for (String role : List.of("MANAGER", "SERVICE_ADVISOR", "SUPERVISOR", "SENIOR_TECHNICIAN", "TECHNICIAN", "HELPER", "USER")) {
            Caller c = new Caller(10L, role, 10L, "");
            assertEquals(403, statusOf(() -> service.upsert(c, 5L, 10, 2026, 100, 0, 0, null)), role);
            assertEquals(403, statusOf(() -> service.markPaid(c, 3L)), role);
            assertEquals(403, statusOf(() -> service.delete(c, 3L)), role);
        }
        verify(salaryRepository, never()).save(any());
        verify(salaryRepository, never()).delete(any());
    }

    @Test
    void ownerAndGmCanWriteForTheirDealer() {
        for (String role : List.of("OWNER", "GM")) {
            Caller c = new Caller(11L, role, 10L, "");
            assertEquals(1100.0, service.upsert(c, 5L, 10, 2026, 1000, 200, 100, "n").getNetPay(), 0.001, role);
        }
    }

    @Test
    void monthlyPayrollIsDealerScopedAndAdminSeesAll() {
        when(salaryRepository.findByMonthAndYearForDealer(10, 2026, 10L)).thenReturn(List.of(salary));
        when(salaryRepository.findByMonthAndYearOrderByTechnicianId(10, 2026)).thenReturn(List.of(salary, salary));
        assertEquals(1, service.byMonthYear(dealer10, 10, 2026).size());
        assertEquals(2, service.byMonthYear(admin, 10, 2026).size());
        verify(salaryRepository, never()).findByMonthAndYearOrderByTechnicianId(10, 2026 + 1);
    }

    @Test
    void anotherDealersTechnicianSalariesAreForbidden() {
        assertEquals(403, statusOf(() -> service.byTechnician(dealer20, 5L)));
        assertEquals(403, statusOf(() -> service.upsert(dealer20, 5L, 10, 2026, 1, 0, 0, null)));
        assertEquals(403, statusOf(() -> service.markPaid(dealer20, 3L)));
        assertEquals(403, statusOf(() -> service.delete(dealer20, 3L)));
        assertNull(salary.getPaidDate());
        verify(salaryRepository, never()).save(any());
        verify(salaryRepository, never()).delete(any());
        verify(salaryRepository, never()).deleteById(any());
    }

    @Test
    void ownDealerCanPayAndDelete() {
        assertEquals("PAID", service.markPaid(dealer10, 3L).getStatus());
        service.delete(dealer10, 3L);
        verify(salaryRepository).delete(salary);
    }

    @Test
    void adminIsUnscoped() {
        assertEquals("PAID", service.markPaid(admin, 3L).getStatus());
        verifyNoInteractions(assignmentRepository);
    }

    @Test
    void invalidInputIsRejected() {
        assertEquals(400, statusOf(() -> service.upsert(dealer10, 5L, 13, 2026, 1, 0, 0, null)));
        assertEquals(400, statusOf(() -> service.upsert(dealer10, 5L, 10, 2026, -1, 0, 0, null)));
        assertEquals(400, statusOf(() -> service.upsert(dealer10, null, 10, 2026, 1, 0, 0, null)));
    }
}
