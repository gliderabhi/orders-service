package com.sevis.ordersservice.controller;

import com.sevis.common.security.Caller;
import com.sevis.ordersservice.service.InvoiceService;
import com.sevis.ordersservice.service.JobCardService;
import com.sevis.ordersservice.service.IdempotencyStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrdersControllerIdentityTest {

    private final JobCardService jobCards = mock(JobCardService.class);
    private final InvoiceService invoices = mock(InvoiceService.class);
    private final JobCardController controller = new JobCardController(jobCards, invoices, mock(IdempotencyStore.class));

    private void as(Caller caller) {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setAttribute(Caller.ATTRIBUTE, caller);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
    }

    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void jobCardReadUsesDealerOfStaffCaller() {
        as(new Caller(9L, "MANAGER", 4L, ""));
        controller.getById(1L);
        verify(jobCards).getById(1L, 4L);
    }

    @Test
    void invoiceGenerationNoLongerTrustsCallerAsDealerForOthers() {
        as(new Caller(9L, "MANAGER", 4L, ""));
        controller.generateInvoice(1L);
        verify(invoices).generateOrUpdateInvoice(1L, 4L);
    }

    @Test
    void deleteLabourUsesDealerScopeForManagersToo() {
        as(new Caller(9L, "MANAGER", 4L, ""));
        controller.deleteLabour(1L, 2L);
        verify(jobCards).deleteLabour(1L, 2L, 4L);
    }

    @Test
    void everyStaffRoleCannotDeleteParts() {
        for (String role : new String[]{"TECHNICIAN", "SENIOR_TECHNICIAN", "HELPER"}) {
            as(new Caller(9L, role, 4L, ""));
            assertEquals(403, assertThrows(ResponseStatusException.class, () -> controller.deletePart(1L, 2L)).getStatusCode().value());
        }
        verifyNoInteractions(jobCards);
    }

    @Test
    void staffCannotRecordPaymentOrGenerateInvoiceOrCreate() {
        as(new Caller(9L, "SENIOR_TECHNICIAN", 4L, ""));
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> controller.updatePayment(1L, "CASH", "PAID")).getStatusCode().value());
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> controller.generateInvoice(1L)).getStatusCode().value());
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> controller.updateBilling(1L, new com.sevis.ordersservice.dto.request.BillingUpdateRequest())).getStatusCode().value());
        verifyNoInteractions(jobCards);
        verifyNoInteractions(invoices);
    }

    @Test
    void staffCannotDeliverOrCloseButCanProgress() {
        as(new Caller(9L, "HELPER", 4L, ""));
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> controller.updateStatus(1L, "CLOSED")).getStatusCode().value());
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> controller.updateStatus(1L, "delivered")).getStatusCode().value());
        controller.updateStatus(1L, "IN_PROGRESS");
        verify(jobCards).updateStatus(1L, "IN_PROGRESS", 4L);
    }

    @Test
    void foreignProductRolesAreRejectedEverywhere() {
        as(new Caller(9L, "CUSTOMER", null, ""));
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> controller.getById(1L)).getStatusCode().value());
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> controller.getAll(null, null)).getStatusCode().value());
        verifyNoInteractions(jobCards);
    }

    @Test
    void malformedDateIsBadRequest() {
        as(new Caller(9L, "MANAGER", 4L, ""));
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> controller.getAll("not-a-date", null)).getStatusCode().value());
    }

    @Test
    void requestWithoutIdentityIsRejected() {
        assertEquals(401, assertThrows(ResponseStatusException.class, () -> controller.getById(1L)).getStatusCode().value());
        verifyNoInteractions(jobCards);
    }
}
