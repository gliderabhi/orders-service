package com.sevis.ordersservice.service;

import com.sevis.ordersservice.dto.request.LabourItemRequest;
import com.sevis.ordersservice.model.Customer;
import com.sevis.ordersservice.model.JobCard;
import com.sevis.ordersservice.model.Vehicle;
import com.sevis.ordersservice.repository.JobCardRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobCardServiceOwnershipTest {

    @Mock private JobCardRepository jobCardRepository;
    @Mock private com.sevis.ordersservice.repository.CustomerRepository customerRepository;
    @Mock private com.sevis.ordersservice.repository.VehicleRepository vehicleRepository;
    @Mock private com.sevis.ordersservice.repository.TechnicianRepository technicianRepository;
    @Mock private InvoiceService invoiceService;
    @Mock private NumberSequenceService numberSequenceService;
    @Mock private StockClient stockClient;
    @Mock private com.sevis.ordersservice.repository.DealerProfileRepository dealerProfileRepository;
    @Mock private com.sevis.ordersservice.repository.JobCardStatusHistoryRepository statusHistoryRepository;
    @Spy private org.springframework.transaction.support.TransactionTemplate tx = new org.springframework.transaction.support.TransactionTemplate(mock(org.springframework.transaction.PlatformTransactionManager.class));
    @InjectMocks private JobCardService service;

    private JobCard card;

    @BeforeEach
    void setUp() {
        Customer c = new Customer();
        c.setPhone("9999999999");
        Vehicle v = new Vehicle();
        v.setRegNumber("UP32AB1234");
        card = new JobCard();
        card.setId(1L);
        card.setDealerId(10L);
        card.setCustomer(c);
        card.setVehicle(v);
        card.setStatus("CLOSED");
        lenient().when(jobCardRepository.findById(1L)).thenReturn(Optional.of(card));
        lenient().when(jobCardRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(card));
        lenient().when(jobCardRepository.save(any(JobCard.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static void assertForbidden(org.junit.jupiter.api.function.Executable call) {
        assertEquals(403, assertThrows(ResponseStatusException.class, call).getStatusCode().value());
    }

    @Test
    void getByIdOfAnotherDealerIsForbidden() {
        assertForbidden(() -> service.getById(1L, 99L));
    }

    @Test
    void getByIdOwnAndAdminAllowed() {
        assertEquals(1L, service.getById(1L, 10L).getId());
        assertEquals(1L, service.getById(1L, null).getId());
    }

    @Test
    void missingCardIs404() {
        when(jobCardRepository.findById(404L)).thenReturn(Optional.empty());
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> service.getById(404L, 10L)).getStatusCode().value());
    }

    @Test
    void pdfOfAnotherDealerIsForbidden() {
        assertForbidden(() -> service.generatePdf(1L, 99L));
    }

    @Test
    void statusUpdateOfAnotherDealerIsForbiddenAndUnchanged() {
        assertForbidden(() -> service.updateStatus(1L, "OPEN", 99L));
        assertEquals("CLOSED", card.getStatus());
        verify(jobCardRepository, never()).save(any());
    }

    @Test
    void paymentUpdateOfAnotherDealerIsForbidden() {
        assertForbidden(() -> service.updatePayment(1L, "CASH", "PAID", 99L));
        verifyNoInteractions(invoiceService);
    }

    @Test
    void paymentPaidGeneratesInvoiceScopedToCallerNotZero() {
        service.updatePayment(1L, "CASH", "PAID", 10L);
        verify(invoiceService).generateOrUpdateInvoice(1L, 10L);
    }

    @Test
    void billingAndItemMutationsOfAnotherDealerAreForbidden() {
        assertForbidden(() -> service.updateBilling(1L, new com.sevis.ordersservice.dto.request.BillingUpdateRequest(), 99L));
        assertForbidden(() -> service.addLabour(1L, new LabourItemRequest(), 99L));
        assertForbidden(() -> service.deleteLabour(1L, 5L, 99L));
        assertForbidden(() -> service.addPart(1L, new com.sevis.ordersservice.dto.request.PartItemRequest(), 99L));
        assertForbidden(() -> service.deletePart(1L, 5L, 99L));
        assertForbidden(() -> service.addAncillary(1L, new com.sevis.ordersservice.dto.request.AncillaryItemRequest(), 99L));
        assertForbidden(() -> service.deleteAncillary(1L, 5L, 99L));
        verify(jobCardRepository, never()).save(any());
        verifyNoInteractions(stockClient);
    }

    @Test
    void cardWithoutDealerIsInaccessibleToDealers() {
        card.setDealerId(null);
        assertForbidden(() -> service.getById(1L, 10L));
    }
}
