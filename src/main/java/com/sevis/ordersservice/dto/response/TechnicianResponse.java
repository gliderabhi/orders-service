package com.sevis.ordersservice.dto.response;

import com.sevis.ordersservice.model.DealerTechnicianAssignment;
import com.sevis.ordersservice.model.Technician;

public record TechnicianResponse(
        Long id, String name, String phone, String employeeCode,
        String panNumber, String aadhaarNumber,
        String specialisation, boolean active, Long dealerId,
        String joinedDate, String leftDate
) {
    public static TechnicianResponse of(DealerTechnicianAssignment a) {
        Technician t = a.getTechnician();
        return new TechnicianResponse(
                t.getId(), t.getName(), t.getPhone(), t.getEmployeeCode(),
                mask(t.getPanNumber()), mask(t.getAadhaarNumber()),
                a.getSpecialisation(), a.isActive(), a.getDealerId(),
                a.getJoinedDate() != null ? a.getJoinedDate().toString() : null,
                a.getLeftDate() != null ? a.getLeftDate().toString() : null
        );
    }

    public static String mask(String id) {
        if (id == null || id.isBlank()) return id;
        int keep = Math.min(4, id.length());
        return "*".repeat(id.length() - keep) + id.substring(id.length() - keep);
    }
}
