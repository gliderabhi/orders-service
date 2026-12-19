package com.sevis.ordersservice.service;

import com.sevis.common.security.Caller;
import com.sevis.ordersservice.dto.request.TechnicianRequest;
import com.sevis.ordersservice.dto.response.TechnicianResponse;
import com.sevis.ordersservice.model.DealerTechnicianAssignment;
import com.sevis.ordersservice.model.Technician;
import com.sevis.ordersservice.repository.DealerTechnicianAssignmentRepository;
import com.sevis.ordersservice.repository.TechnicianRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
class TechnicianServiceTest {

    @Mock private TechnicianRepository technicianRepository;
    @Mock private DealerTechnicianAssignmentRepository assignmentRepository;
    @InjectMocks private TechnicianService service;

    private final Caller dealer10 = new Caller(10L, "DEALER", 10L, "");
    private final Caller manager10 = new Caller(11L, "MANAGER", 10L, "");
    private final Caller dealer20 = new Caller(20L, "DEALER", 20L, "");
    private final Caller admin = new Caller(1L, "ADMIN", null, "");

    private Technician tech;
    private DealerTechnicianAssignment assignment10;

    @BeforeEach
    void setUp() {
        tech = new Technician();
        tech.setId(5L);
        tech.setName("Ravi");
        tech.setPanNumber("ABCDE1234F");
        tech.setAadhaarNumber("123456789012");
        assignment10 = new DealerTechnicianAssignment();
        assignment10.setTechnician(tech);
        assignment10.setDealerId(10L);
        lenient().when(technicianRepository.findById(5L)).thenReturn(Optional.of(tech));
        lenient().when(technicianRepository.save(any(Technician.class))).thenAnswer(i -> {
            Technician t = i.getArgument(0);
            if (t.getId() == null) t.setId(77L);
            return t;
        });
        lenient().when(assignmentRepository.save(any(DealerTechnicianAssignment.class))).thenAnswer(i -> i.getArgument(0));
    }

    private TechnicianRequest req(String name, Long bodyDealer, String pan) {
        return new TechnicianRequest(name, "9000000000", "E1", "GENERAL", bodyDealer, pan, null);
    }

    private static int statusOf(org.junit.jupiter.api.function.Executable call) {
        return assertThrows(ResponseStatusException.class, call).getStatusCode().value();
    }

    @Test
    void createTakesDealerFromIdentityIgnoringBody() {
        DealerTechnicianAssignment a = service.create(manager10, req("Sita", 999L, null));
        assertEquals(10L, a.getDealerId());
    }

    @Test
    void adminMustSupplyDealerAndCanChooseIt() {
        assertEquals(400, statusOf(() -> service.create(admin, req("Sita", null, null))));
        assertEquals(30L, service.create(admin, req("Sita", 30L, null)).getDealerId());
    }

    @Test
    void createRejectsMissingOrBlankName() {
        assertEquals(400, statusOf(() -> service.create(dealer10, req(null, null, null))));
        assertEquals(400, statusOf(() -> service.create(dealer10, req("   ", null, null))));
        assertEquals(400, statusOf(() -> service.create(dealer10, req("x".repeat(101), null, null))));
        verify(technicianRepository, never()).save(any());
    }

    @Test
    void staffAndUnknownRolesCannotManageTechnicians() {
        for (String role : List.of("TECHNICIAN", "SENIOR_TECHNICIAN", "HELPER", "USER")) {
            Caller c = new Caller(9L, role, 10L, "");
            assertEquals(403, statusOf(() -> service.create(c, req("Sita", null, null))), role);
            assertEquals(403, statusOf(() -> service.update(c, 5L, req("Sita", null, null))), role);
            assertEquals(403, statusOf(() -> service.deactivate(c, 5L)), role);
            assertEquals(403, statusOf(() -> service.reassign(c, 5L, "AC", null)), role);
        }
    }

    @Test
    void createDoesNotHijackTechnicianActiveWithAnotherDealer() {
        DealerTechnicianAssignment other = new DealerTechnicianAssignment();
        other.setTechnician(tech);
        other.setDealerId(10L);
        other.setActive(true);
        when(technicianRepository.findByNameIgnoreCaseAndPanNumber("Ravi", "ABCDE1234F")).thenReturn(Optional.of(tech));
        when(assignmentRepository.findActiveByTechnicianId(5L)).thenReturn(Optional.of(other));

        assertEquals(409, statusOf(() -> service.create(dealer20, req("Ravi", null, "abcde1234f"))));
        assertTrue(other.isActive());
        verify(assignmentRepository, never()).save(any());
    }

    @Test
    void updateOfAnotherDealersTechnicianIsForbiddenAndUnchanged() {
        when(assignmentRepository.findActiveByTechnicianId(5L)).thenReturn(Optional.of(assignment10));
        assertEquals(403, statusOf(() -> service.update(dealer20, 5L, req("Hacked", 20L, null))));
        assertEquals("Ravi", tech.getName());
        assertEquals(10L, assignment10.getDealerId());
        verify(technicianRepository, never()).save(any());
    }

    @Test
    void updateKeepsDealerAndIgnoresMaskedIdentifiers() {
        when(assignmentRepository.findActiveByTechnicianId(5L)).thenReturn(Optional.of(assignment10));
        TechnicianRequest r = new TechnicianRequest("Ravi K", "9", "E2", "AC", 999L, "******234F", "********9012");
        DealerTechnicianAssignment a = service.update(manager10, 5L, r);
        assertEquals(10L, a.getDealerId());
        assertEquals("Ravi K", tech.getName());
        assertEquals("ABCDE1234F", tech.getPanNumber());
        assertEquals("123456789012", tech.getAadhaarNumber());
    }

    @Test
    void updateRejectsBlankName() {
        assertEquals(400, statusOf(() -> service.update(dealer10, 5L, req("", null, null))));
    }

    @Test
    void deactivateOfAnotherDealersTechnicianIsForbidden() {
        when(assignmentRepository.findActiveByTechnicianId(5L)).thenReturn(Optional.of(assignment10));
        assertEquals(403, statusOf(() -> service.deactivate(dealer20, 5L)));
        assertTrue(assignment10.isActive());
        service.deactivate(dealer10, 5L);
        assertFalse(assignment10.isActive());
    }

    @Test
    void reassignByNonOwnerIsForbiddenAndBodyDealerIgnored() {
        when(assignmentRepository.findActiveByTechnicianId(5L)).thenReturn(Optional.of(assignment10));
        assertEquals(403, statusOf(() -> service.reassign(dealer20, 5L, "AC", 20L)));
        assertTrue(assignment10.isActive());

        DealerTechnicianAssignment moved = service.reassign(dealer10, 5L, "AC", 20L);
        assertEquals(10L, moved.getDealerId());
        assertFalse(assignment10.isActive());
    }

    @Test
    void reassignOfUnassignedTechnicianByStrangerIsForbidden() {
        when(assignmentRepository.findActiveByTechnicianId(5L)).thenReturn(Optional.empty());
        when(assignmentRepository.existsByTechnicianIdAndDealerId(5L, 20L)).thenReturn(false);
        assertEquals(403, statusOf(() -> service.reassign(dealer20, 5L, "AC", null)));
    }

    @Test
    void adminCanReassignToChosenDealer() {
        when(assignmentRepository.findActiveByTechnicianId(5L)).thenReturn(Optional.of(assignment10));
        assertEquals(30L, service.reassign(admin, 5L, "AC", 30L).getDealerId());
    }

    @Test
    void listIsScopedToDealerAndAdminSeesAll() {
        when(assignmentRepository.findByDealerId(10L)).thenReturn(List.of(assignment10));
        when(assignmentRepository.findAll()).thenReturn(List.of(assignment10, assignment10));
        assertEquals(1, service.list(manager10, false).size());
        assertEquals(2, service.list(admin, false).size());
        verify(assignmentRepository, never()).findByDealerId(20L);
    }

    @Test
    void responsesNeverExposeFullPanOrAadhaar() {
        TechnicianResponse r = TechnicianResponse.of(assignment10);
        assertEquals("******234F", r.panNumber());
        assertEquals("********9012", r.aadhaarNumber());
        assertFalse(r.panNumber().contains("ABCDE"));
        assertNull(TechnicianResponse.mask(null));
        assertEquals("12", TechnicianResponse.mask("12"));
    }

    @Test
    void createPersistsPanUppercased() {
        service.create(dealer10, req("New Guy", null, "abcde1234f"));
        ArgumentCaptor<Technician> saved = ArgumentCaptor.forClass(Technician.class);
        verify(technicianRepository).save(saved.capture());
        assertEquals("ABCDE1234F", saved.getValue().getPanNumber());
    }
}
