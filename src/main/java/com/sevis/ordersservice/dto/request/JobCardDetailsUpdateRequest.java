package com.sevis.ordersservice.dto.request;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class JobCardDetailsUpdateRequest {

    private CustomerPart customer;
    private VehiclePart vehicle;
    private JobCardPart jobCard;

    @Getter
    @Setter
    public static class CustomerPart {
        private String name;
        private String phone;
        private String email;
        private String address;
        private String fatherName;
        private String customerType;
        private String customerGstin;
        private String pan;
        private String accountCode;
        private String pincode;
        private String state;
        private String stateCode;
        private String billingAddress;
        private String keyAccountNumber;
    }

    @Getter
    @Setter
    public static class VehiclePart {
        private String model;
        private String chassisNo;
        private String engineNo;
        private String insuranceCompany;
        private String insuranceType;
        private String insuranceExpiryDate;
    }

    @Getter
    @Setter
    public static class JobCardPart {
        private String customerPoNumber;
        private String customerPoDate;
        private String specialObservations;
        private String placeOfSupply;
        private String nextServiceDate;
        private String warrantyExpired;
        private String paymentMethod;
        private String preparedBy;
        private String externalJobCardNumber;
    }
}
