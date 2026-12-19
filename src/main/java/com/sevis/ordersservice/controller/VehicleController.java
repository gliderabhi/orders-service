package com.sevis.ordersservice.controller;

import com.sevis.common.security.Caller;
import com.sevis.ordersservice.dto.response.VehicleHistoryEntry;
import com.sevis.ordersservice.model.Vehicle;
import com.sevis.ordersservice.repository.JobCardRepository;
import com.sevis.ordersservice.repository.VehicleRepository;
import com.sevis.ordersservice.service.VehicleHistoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/vehicles")
@RequiredArgsConstructor
public class VehicleController {

    private final VehicleRepository vehicleRepository;
    private final JobCardRepository jobCardRepository;
    private final VehicleHistoryService vehicleHistoryService;

    @GetMapping
    public List<Vehicle> getAll() {
        Caller caller = Caller.current();
        caller.requireWorkshopUser();
        Long scope = caller.scope();
        return scope == null ? vehicleRepository.findAll() : vehicleRepository.findByDealerId(scope);
    }

    @GetMapping("/{id}")
    public Vehicle getById(@PathVariable Long id) {
        Vehicle v = vehicleRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Vehicle not found"));
        Caller caller = Caller.current();
        caller.requireWorkshopUser();
        Long scope = caller.scope();
        if (scope != null && !scope.equals(v.getDealerId()) && !jobCardRepository.existsByVehicleIdAndDealerId(id, scope)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }
        return v;
    }

    @GetMapping("/{id}/history")
    public List<VehicleHistoryEntry> getHistory(@PathVariable Long id) {
        Vehicle v = getById(id);
        return vehicleHistoryService.historyAcrossDealers(v, Caller.current().scope());
    }
}
