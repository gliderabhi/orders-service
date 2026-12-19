package com.sevis.ordersservice.service;

import com.sevis.common.security.Caller;
import com.sevis.ordersservice.dto.request.TechnicianRequest;
import com.sevis.ordersservice.model.DealerTechnicianAssignment;
import com.sevis.ordersservice.model.Technician;
import com.sevis.ordersservice.repository.DealerTechnicianAssignmentRepository;
import com.sevis.ordersservice.repository.TechnicianRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class TechnicianService {

    private static final int MAX_NAME_LENGTH = 100;

    private final TechnicianRepository technicianRepository;
    private final DealerTechnicianAssignmentRepository assignmentRepository;

    @Transactional(readOnly = true)
    public List<DealerTechnicianAssignment> list(Caller caller, boolean activeOnly) {
        Long scope = caller.scope();
        if (scope == null) {
            return activeOnly ? assignmentRepository.findByActiveTrue() : assignmentRepository.findAll();
        }
        return activeOnly ? assignmentRepository.findByDealerIdAndActiveTrue(scope) : assignmentRepository.findByDealerId(scope);
    }

    @Transactional
    public DealerTechnicianAssignment create(Caller caller, TechnicianRequest req) {
        caller.requireAdminOrManagement();
        String name = validName(req.name());
        Long dealerId = targetDealer(caller, req.dealerId());
        Technician t = resolveOrCreate(name, req, dealerId);

        assignmentRepository.findActiveByTechnicianId(t.getId()).ifPresent(this::close);
        return open(t, dealerId, req.specialisation());
    }

    @Transactional
    public DealerTechnicianAssignment update(Caller caller, Long id, TechnicianRequest req) {
        caller.requireAdminOrManagement();
        String name = validName(req.name());
        DealerTechnicianAssignment a = activeOwned(caller, id);
        Technician t = a.getTechnician();
        t.setName(name);
        t.setPhone(req.phone());
        t.setEmployeeCode(req.employeeCode());
        if (hasId(req.panNumber()))      t.setPanNumber(req.panNumber().toUpperCase().trim());
        if (hasId(req.aadhaarNumber()))  t.setAadhaarNumber(req.aadhaarNumber().trim());
        technicianRepository.save(t);
        a.setSpecialisation(req.specialisation());
        return assignmentRepository.save(a);
    }

    @Transactional
    public void deactivate(Caller caller, Long id) {
        caller.requireAdminOrManagement();
        close(activeOwned(caller, id));
    }

    @Transactional
    public DealerTechnicianAssignment reassign(Caller caller, Long id, String specialisation, Long requestedDealerId) {
        caller.requireAdminOrManagement();
        Technician t = technicianRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Technician not found"));
        Long dealerId = targetDealer(caller, requestedDealerId);
        Optional<DealerTechnicianAssignment> active = assignmentRepository.findActiveByTechnicianId(id);
        if (!caller.isAdmin()) {
            boolean ownsActive = active.map(a -> dealerId.equals(a.getDealerId())).orElse(false);
            boolean wasMine = active.isEmpty() && assignmentRepository.existsByTechnicianIdAndDealerId(id, dealerId);
            if (!ownsActive && !wasMine) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }
        active.ifPresent(this::close);
        return open(t, dealerId, specialisation);
    }

    private Technician resolveOrCreate(String name, TechnicianRequest req, Long dealerId) {
        String pan  = hasId(req.panNumber())     ? req.panNumber().toUpperCase().trim() : null;
        String aadh = hasId(req.aadhaarNumber()) ? req.aadhaarNumber().trim()           : null;

        Optional<Technician> match = Optional.empty();
        if (pan != null) match = technicianRepository.findByNameIgnoreCaseAndPanNumber(name, pan);
        if (match.isEmpty() && aadh != null) match = technicianRepository.findByNameIgnoreCaseAndAadhaarNumber(name, aadh);

        if (match.isPresent()) {
            Technician t = match.get();
            assignmentRepository.findActiveByTechnicianId(t.getId()).ifPresent(a -> {
                if (!dealerId.equals(a.getDealerId())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Technician is already active with another dealer");
                }
            });
            t.setPhone(req.phone());
            t.setEmployeeCode(req.employeeCode());
            if (pan  != null && t.getPanNumber()     == null) t.setPanNumber(pan);
            if (aadh != null && t.getAadhaarNumber() == null) t.setAadhaarNumber(aadh);
            return technicianRepository.save(t);
        }

        Technician t = new Technician();
        t.setName(name);
        t.setPhone(req.phone());
        t.setEmployeeCode(req.employeeCode());
        if (pan  != null) t.setPanNumber(pan);
        if (aadh != null) t.setAadhaarNumber(aadh);
        return technicianRepository.save(t);
    }

    private DealerTechnicianAssignment activeOwned(Caller caller, Long technicianId) {
        DealerTechnicianAssignment a = assignmentRepository.findActiveByTechnicianId(technicianId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No active assignment found"));
        caller.requireOwner(a.getDealerId());
        return a;
    }

    private Long targetDealer(Caller caller, Long requested) {
        if (!caller.isAdmin()) return caller.tenantId();
        if (requested == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "dealerId is required");
        return requested;
    }

    private DealerTechnicianAssignment open(Technician t, Long dealerId, String specialisation) {
        DealerTechnicianAssignment a = new DealerTechnicianAssignment();
        a.setTechnician(t);
        a.setSpecialisation(specialisation);
        a.setDealerId(dealerId);
        a.setActive(true);
        a.setJoinedDate(LocalDate.now());
        return assignmentRepository.save(a);
    }

    private void close(DealerTechnicianAssignment a) {
        a.setActive(false);
        a.setLeftDate(LocalDate.now());
        assignmentRepository.save(a);
    }

    private static String validName(String name) {
        if (name == null || name.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name is required");
        String n = name.trim();
        if (n.length() > MAX_NAME_LENGTH) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name is too long");
        return n;
    }

    private static boolean hasId(String v) {
        return v != null && !v.isBlank() && v.indexOf('*') < 0;
    }
}
