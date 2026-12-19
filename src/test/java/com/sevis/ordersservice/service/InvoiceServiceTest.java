package com.sevis.ordersservice.service;

import com.sevis.ordersservice.dto.response.InvoiceDetailResponse;
import com.sevis.ordersservice.model.*;
import com.sevis.ordersservice.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InvoiceServiceTest {

    @Mock private InvoiceRepository invoiceRepository;
    @Mock private CustomerRepository customerRepository;
    @Mock private VehicleRepository vehicleRepository;
    @Mock private JobCardRepository jobCardRepository;
    @Mock private RestTemplate restTemplate;
    @Mock private NumberSequenceService numberSequenceService;
    @Mock private com.sevis.ordersservice.repository.PaymentRepository paymentRepository;
    @Mock private DealerProfileRepository dealerProfileRepository;
    @InjectMocks private InvoiceService service;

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
        card.setServiceType("PERIODIC_SERVICE");
        lenient().when(jobCardRepository.findById(1L)).thenReturn(Optional.of(card));
        lenient().when(invoiceRepository.findByJobCardId(1L)).thenReturn(List.of());
        lenient().when(invoiceRepository.save(any(Invoice.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static void assertForbidden(org.junit.jupiter.api.function.Executable call) {
        assertEquals(403, assertThrows(ResponseStatusException.class, call).getStatusCode().value());
    }

    private JobCardPart part(String number, String description, double qty, double unit) {
        JobCardPart p = new JobCardPart();
        p.setJobCard(card);
        p.setPartNumber(number);
        p.setDescription(description);
        p.setQuantity(qty);
        p.setUnitPrice(unit);
        p.setTotalPrice(qty * unit);
        return p;
    }

    private Invoice invoiceOf(Long id, Long dealerId) {
        Invoice i = new Invoice();
        i.setId(id);
        i.setDealerId(dealerId);
        i.setJobCard(card);
        return i;
    }

    @Test
    void exchangePartPartNumberUsesRealPriceNotHardcodedAmount() {
        JobCardBilling b = new JobCardBilling();
        b.setCgstRate(9);
        b.setSgstRate(9);
        card.setBilling(b);
        card.getParts().add(part("885101990315", "ALTERNATOR", 1, 5000));

        InvoiceDetailResponse resp = service.generateOrUpdateInvoice(1L, 10L);

        InvoiceDetailResponse.LineItemInfo li = resp.getLineItems().get(0);
        assertEquals(5000.0, li.getTaxableAmount(), 0.001);
        assertEquals(450.0, li.getCgstAmount(), 0.001);
        assertEquals(450.0, li.getSgstAmount(), 0.001);
        assertEquals(5900.0, li.getTotalAmount(), 0.001);
        assertEquals(5900.0, resp.getGrandTotal(), 0.001);
    }

    @Test
    void exchangeDescriptionUsesRealPrice() {
        card.getParts().add(part("ANY-1", "Old Battery EXCHANGE", 2, 750));

        InvoiceDetailResponse resp = service.generateOrUpdateInvoice(1L, 10L);

        assertEquals(1500.0, resp.getLineItems().get(0).getTaxableAmount(), 0.001);
        assertEquals(1500.0, resp.getPartsNetTaxableAmount(), 0.001);
    }

    @Test
    void generateForAnotherDealersCardIsForbiddenAndNothingSaved() {
        assertForbidden(() -> service.generateOrUpdateInvoice(1L, 99L));
        verify(invoiceRepository, never()).save(any());
    }

    @Test
    void regenerationKeepsOriginalDealerEvenWhenAdminTriggersIt() {
        Invoice existing = invoiceOf(7L, 10L);
        existing.setInvoiceNumber("INV-1");
        when(invoiceRepository.findByJobCardId(1L)).thenReturn(List.of(existing));

        service.generateOrUpdateInvoice(1L, null);

        ArgumentCaptor<Invoice> saved = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(saved.capture());
        assertEquals(10L, saved.getValue().getDealerId());
    }

    @Test
    void newInvoiceTakesDealerFromJobCardNotCaller() {
        service.generateOrUpdateInvoice(1L, null);
        ArgumentCaptor<Invoice> saved = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(saved.capture());
        assertEquals(10L, saved.getValue().getDealerId());
    }

    @Test
    void getByIdAndPdfOfAnotherDealersInvoiceAreForbidden() {
        when(invoiceRepository.findById(7L)).thenReturn(Optional.of(invoiceOf(7L, 10L)));
        assertForbidden(() -> service.getById(7L, 99L));
        assertForbidden(() -> service.generatePdf(7L, 99L));
        assertEquals(7L, service.getById(7L, 10L).getId());
        assertEquals(7L, service.getById(7L, null).getId());
    }

    @Test
    void invoiceOwnershipFollowsJobCardWhenInvoiceDealerWasCorrupted() {
        when(invoiceRepository.findById(7L)).thenReturn(Optional.of(invoiceOf(7L, 99L)));
        assertForbidden(() -> service.getById(7L, 99L));
        assertEquals(7L, service.getById(7L, 10L).getId());
    }

    @Test
    void invoicesByJobCardOfAnotherDealerAreForbidden() {
        assertForbidden(() -> service.getByJobCard(1L, 99L));
        verify(invoiceRepository, never()).findByJobCardId(any());
    }

    @Test
    void missingInvoiceIs404() {
        when(invoiceRepository.findById(8L)).thenReturn(Optional.empty());
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> service.getById(8L, 10L)).getStatusCode().value());
    }

    private static byte[] pdfOfText(String text) throws Exception {
        try (org.apache.pdfbox.pdmodel.PDDocument doc = new org.apache.pdfbox.pdmodel.PDDocument();
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            org.apache.pdfbox.pdmodel.PDPage page = new org.apache.pdfbox.pdmodel.PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(600, 1200));
            doc.addPage(page);
            try (org.apache.pdfbox.pdmodel.PDPageContentStream cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(doc, page)) {
                cs.setFont(new org.apache.pdfbox.pdmodel.font.PDType1Font(org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA), 6);
                float y = 1180;
                for (String line : text.split("\n")) {
                    cs.beginText();
                    cs.newLineAtOffset(10, y);
                    cs.showText(line.replaceAll("[^\\x20-\\x7E]", "-"));
                    cs.endText();
                    y -= 8;
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    @Test
    void uploadedDmsPdfStoresHsnPartNumberAndJobCodeOnJobCard() throws Exception {
        String text = new String(getClass().getResourceAsStream("/invoice/tata_dms_text.txt").readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        when(jobCardRepository.save(any(JobCard.class))).thenAnswer(i -> i.getArgument(0));
        when(customerRepository.save(any(Customer.class))).thenAnswer(i -> i.getArgument(0));
        when(vehicleRepository.save(any(Vehicle.class))).thenAnswer(i -> i.getArgument(0));

        service.uploadPdf(pdfOfText(text), 10L);

        ArgumentCaptor<JobCard> jc = ArgumentCaptor.forClass(JobCard.class);
        verify(jobCardRepository).save(jc.capture());
        assertEquals(1, jc.getValue().getParts().size());
        JobCardPart part = jc.getValue().getParts().get(0);
        assertEquals("8708.99.00", part.getHsnCode());
        assertEquals("SLEEVE0015", part.getPartNumber());
        assertEquals("PR. PIPE JOINT", part.getDescription());
        assertEquals(2, jc.getValue().getLabourItems().size());
        assertEquals("420014", jc.getValue().getLabourItems().get(0).getJobCode());
        assertEquals("998714", jc.getValue().getLabourItems().get(0).getHsnCode());
        assertEquals("420002", jc.getValue().getLabourItems().get(1).getJobCode());
        assertFalse(jc.getValue().getLabourItems().get(1).getDescription().contains("420002"));
    }
}
