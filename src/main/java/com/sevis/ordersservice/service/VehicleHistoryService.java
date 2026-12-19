package com.sevis.ordersservice.service;

import com.sevis.ordersservice.dto.response.VehicleHistoryEntry;
import com.sevis.ordersservice.model.JobCard;
import com.sevis.ordersservice.model.Vehicle;
import com.sevis.ordersservice.repository.JobCardRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class VehicleHistoryService {

    private final JobCardRepository jobCardRepository;

    @Transactional(readOnly = true)
    public List<VehicleHistoryEntry> historyAcrossDealers(Vehicle vehicle, Long scope) {
        String reg = normalizeReg(vehicle.getRegNumber());
        String chassis = vehicle.getChassisNo() == null ? "" : vehicle.getChassisNo().trim().toUpperCase(Locale.ROOT);
        return jobCardRepository.findAcrossDealers(reg, chassis).stream()
                .map(jc -> toEntry(jc, scope == null || scope.equals(jc.getDealerId())))
                .toList();
    }

    private VehicleHistoryEntry toEntry(JobCard jc, boolean full) {
        List<String> work = new ArrayList<>();
        jc.getLabourItems().forEach(l -> work.add(l.getDescription()));
        jc.getParts().forEach(p -> work.add(p.getDescription()));
        String dealer = jc.getDealerName() != null && !jc.getDealerName().isBlank()
                ? jc.getDealerName() : "Dealer #" + jc.getDealerId();
        return new VehicleHistoryEntry(
                full ? jc.getId() : null,
                full ? jc.getJobCardNumber() : null,
                dealer,
                full,
                jc.getServiceType(),
                jc.getStatus(),
                jc.getDateIn() != null ? jc.getDateIn().toString() : null,
                jc.getKmIn(),
                full ? jc.getCustomerComplaint() : null,
                work,
                full && jc.getBilling() != null ? jc.getBilling().getGrandTotal() : null);
    }

    static String normalizeReg(String reg) {
        return reg == null ? "" : reg.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }
}
