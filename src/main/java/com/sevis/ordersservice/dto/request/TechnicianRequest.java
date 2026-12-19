package com.sevis.ordersservice.dto.request;

public record TechnicianRequest(
        String name, String phone, String employeeCode,
        String specialisation, Long dealerId,
        String panNumber, String aadhaarNumber
) {}
