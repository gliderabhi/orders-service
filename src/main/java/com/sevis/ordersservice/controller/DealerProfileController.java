package com.sevis.ordersservice.controller;

import com.sevis.common.security.Caller;
import com.sevis.ordersservice.model.DealerProfile;
import com.sevis.ordersservice.service.DealerProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/dealer-profile")
@RequiredArgsConstructor
public class DealerProfileController {

    private final DealerProfileService service;

    @GetMapping
    public DealerProfile get() {
        Caller caller = Caller.current();
        caller.requireWorkshopUser();
        return service.get(caller.tenantId());
    }

    @PutMapping
    public DealerProfile save(@RequestBody DealerProfile body) {
        Caller caller = Caller.current();
        caller.requireManagement();
        return service.save(caller.tenantId(), body);
    }
}
