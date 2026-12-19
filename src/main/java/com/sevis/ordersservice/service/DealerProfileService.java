package com.sevis.ordersservice.service;

import com.sevis.ordersservice.model.DealerProfile;
import com.sevis.ordersservice.repository.DealerProfileRepository;
import com.sevis.ordersservice.util.GstinValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class DealerProfileService {

    private final DealerProfileRepository repository;

    @Transactional(readOnly = true)
    public DealerProfile get(Long dealerId) {
        return repository.findByDealerId(dealerId).orElseGet(() -> {
            DealerProfile empty = new DealerProfile();
            empty.setDealerId(dealerId);
            return empty;
        });
    }

    @Transactional
    public DealerProfile save(Long dealerId, DealerProfile in) {
        if (dealerId == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dealer is required");
        DealerProfile p = repository.findByDealerId(dealerId).orElseGet(DealerProfile::new);
        p.setDealerId(dealerId);
        p.setLegalName(blankToNull(in.getLegalName()));
        p.setAddressLine1(blankToNull(in.getAddressLine1()));
        p.setAddressLine2(blankToNull(in.getAddressLine2()));
        p.setCity(blankToNull(in.getCity()));
        p.setDistrict(blankToNull(in.getDistrict()));
        p.setState(blankToNull(in.getState()));
        p.setPincode(blankToNull(in.getPincode()));
        p.setPhone(blankToNull(in.getPhone()));
        p.setEmail(blankToNull(in.getEmail()));
        p.setPan(blankToNull(in.getPan()));
        p.setGstin(blankToNull(in.getGstin()));
        p.setInvoicePrefix(blankToNull(in.getInvoicePrefix()));
        p.setJobCardPrefix(blankToNull(in.getJobCardPrefix()));
        p.setCourtCity(blankToNull(in.getCourtCity()));
        p.setAuthorisedSignatory(blankToNull(in.getAuthorisedSignatory()));
        String sc = blankToNull(in.getStateCode());
        if (sc == null) sc = GstinValidator.stateCodeOf(p.getGstin());
        p.setStateCode(sc);
        return repository.save(p);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
