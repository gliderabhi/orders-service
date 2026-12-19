package com.sevis.ordersservice.service;

import com.sevis.ordersservice.model.*;
import com.sevis.ordersservice.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class InvoiceTaxCalculationTest {

    @Mock private InvoiceRepository invoiceRepository;
    @Mock private CustomerRepository customerRepository;
    @Mock private VehicleRepository vehicleRepository;
    @Mock private JobCardRepository jobCardRepository;
    @Mock private RestTemplate restTemplate;
    @Mock private NumberSequenceService numberSequenceService;
    @Mock private PaymentRepository paymentRepository;
    @Mock private DealerProfileRepository dealerProfileRepository;
    @InjectMocks private InvoiceService service;

    private JobCard card;
    private DealerProfile profile;

    @BeforeEach
    void setUp() {
        Customer c = new Customer();
        c.setName("RAM");
        c.setPhone("9999999999");
        c.setFatherName("SHYAM");
        c.setPincode("831001");
        c.setState("Jharkhand");
        c.setCustomerGstin("20ALXPD1799D2Z1");
        Vehicle v = new Vehicle();
        v.setRegNumber("JH05AB1234");
        v.setInsuranceCompany("ACME INS");
        v.setInsuranceExpiryDate(LocalDate.of(2027, 3, 15));
        card = new JobCard();
        card.setDealerId(10L);
        card.setCustomer(c);
        card.setVehicle(v);
        card.setServiceType("PERIODIC_SERVICE");
        card.setCustomerPoNumber("PO-7");
        card.setCustomerPoDate(LocalDate.of(2026, 12, 1));
        card.setSpecialObservations("check noise");
        JobCardBilling b = new JobCardBilling();
        b.setCgstRate(9);
        b.setSgstRate(9);
        card.setBilling(b);

        profile = new DealerProfile();
        profile.setLegalName("HILL VIEW MOTORS");
        profile.setAddressLine1("NH 33");
        profile.setCity("Jamshedpur");
        profile.setState("Jharkhand");
        profile.setPincode("831001");
        profile.setStateCode("20");
        profile.setGstin("20AAIFP8502G1ZK");
        profile.setPan("AAIFP8502G");
        profile.setCourtCity("JAMSHEDPUR");
        profile.setAuthorisedSignatory("SIGNER");
    }

    private JobCardPart part(double qty, double rate, Double disc, Double campaign, Double extra) {
        JobCardPart p = new JobCardPart();
        p.setJobCard(card);
        p.setPartNumber("P1");
        p.setDescription("Part");
        p.setQuantity(qty);
        p.setUnitPrice(rate);
        p.setTotalPrice(qty * rate);
        p.setDiscountPercent(disc);
        p.setCampaignDiscountPercent(campaign);
        p.setExtraCharge(extra);
        card.getParts().add(p);
        return p;
    }

    @Test
    void discountAndExtraChargeDriveTaxableAmount() {
        part(2, 500, 10.0, 5.0, 20.0);
        Invoice inv = new Invoice();
        service.populateFromJobCard(inv, card, profile);
        InvoiceLineItem li = inv.getLineItems().get(0);
        assertEquals(1000.0, li.getBaseAmount());
        assertEquals(150.0, li.getDiscountAmount());
        assertEquals(870.0, li.getTaxableAmount());
        assertEquals(78.3, li.getCgstAmount());
        assertEquals(78.3, li.getSgstAmount());
        assertEquals(1026.6, li.getTotalAmount());
        assertEquals(0.0, inv.getIgstAmount());
    }

    @Test
    void intraStateKeepsCgstSgstAndFillsDealerSnapshot() {
        card.getCustomer().setStateCode("20");
        part(1, 100, null, null, null);
        Invoice inv = new Invoice();
        service.populateFromJobCard(inv, card, profile);
        assertEquals("20-Jharkhand", inv.getPlaceOfSupply());
        assertEquals("HILL VIEW MOTORS", inv.getDealerName());
        assertEquals("20", inv.getDealerStateCode());
        assertEquals("JAMSHEDPUR", inv.getCourtCity());
        assertEquals("SIGNER", inv.getPreparedBy());
        assertEquals("NH 33\nJamshedpur, Jharkhand - 831001", inv.getDealerAddress());
        assertEquals("SHYAM", inv.getCustomerFatherName());
        assertEquals("PO-7", inv.getCustomerPoNumber());
        assertEquals("check noise", inv.getSpecialObservations());
        assertEquals("ACME INS", inv.getInsuranceCompany());
        assertEquals("15/03/2027", inv.getInsuranceExpiryDate());
        assertEquals(9.0, inv.getLineItems().get(0).getCgstRate());
    }

    @Test
    void interStateSplitsIntoIgstOnly() {
        card.getCustomer().setStateCode("27");
        card.getCustomer().setState("Maharashtra");
        part(1, 1000, null, null, null);
        Invoice inv = new Invoice();
        service.populateFromJobCard(inv, card, profile);
        InvoiceLineItem li = inv.getLineItems().get(0);
        assertEquals("27-Maharashtra", inv.getPlaceOfSupply());
        assertEquals(18.0, li.getIgstRate());
        assertEquals(180.0, li.getIgstAmount());
        assertEquals(0.0, li.getCgstAmount());
        assertEquals(0.0, li.getSgstAmount());
        assertEquals(180.0, inv.getIgstAmount());
        assertEquals(180.0, inv.getTotalTaxAmount());
        assertEquals(1180.0, inv.getGrandTotal());
    }

    @Test
    void placeOfSupplyFallsBackToDealerStateWhenCustomerHasNone() {
        card.getCustomer().setCustomerGstin(null);
        part(1, 100, null, null, null);
        Invoice inv = new Invoice();
        service.populateFromJobCard(inv, card, profile);
        assertEquals("20-Jharkhand", inv.getPlaceOfSupply());
    }

    @Test
    void jobCardLevelDealerValuesWinOverProfile() {
        card.setDealerName("UPLOADED DEALER");
        card.setPreparedBy("UPLOADED USER");
        part(1, 100, null, null, null);
        Invoice inv = new Invoice();
        service.populateFromJobCard(inv, card, profile);
        assertEquals("UPLOADED DEALER", inv.getDealerName());
        assertEquals("UPLOADED USER", inv.getPreparedBy());
    }

    @Test
    void ancillaryIsIncludedInGrandTotalAndSgstIsRounded() {
        part(1, 100, null, null, null);
        JobCardAncillary a = new JobCardAncillary();
        a.setJobCard(card);
        a.setDescription("Wash");
        a.setAmount(50.0);
        card.getAncillaryItems().add(a);
        Invoice inv = new Invoice();
        service.populateFromJobCard(inv, card, profile);
        assertEquals(13.5, inv.getCgstAmount());
        assertEquals(13.5, inv.getSgstAmount());
        assertEquals(177.0, inv.getGrandTotal());
        assertEquals(27.0, inv.getTotalTaxAmount());
    }
}
