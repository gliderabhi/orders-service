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
        assertEquals("NH 33, Jamshedpur, JH, India, 831001", inv.getDealerAddress());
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

    private JobCardLabour labour(String code, double rate) {
        JobCardLabour l = new JobCardLabour();
        l.setJobCard(card);
        l.setJobCode(code);
        l.setDescription("Labour " + code);
        l.setQuantity(1);
        l.setRate(rate);
        l.setAmount(rate);
        card.getLabourItems().add(l);
        return l;
    }

    @Test
    void lineTotalIsRoundedOnceNotSummedFromRoundedTaxes() {
        part(1, 84.75, null, null, null);
        labour("420014", 400);
        labour("420002", 300);
        Invoice inv = new Invoice();
        service.populateFromJobCard(inv, card, profile);
        assertEquals(7.63, inv.getLineItems().get(0).getCgstAmount());
        assertEquals(7.63, inv.getLineItems().get(0).getSgstAmount());
        assertEquals(100.00, inv.getLineItems().get(0).getTotalAmount());
        assertEquals(472.00, inv.getLineItems().get(1).getTotalAmount());
        assertEquals(354.00, inv.getLineItems().get(2).getTotalAmount());
        assertEquals(141.25, inv.getTotalTaxAmount());
        assertEquals(70.63, inv.getCgstAmount());
        assertEquals(926.00, inv.getGrandTotal());
    }

    @Test
    void interStateLineTotalUsesSingleRounding() {
        card.getCustomer().setStateCode("27");
        card.getCustomer().setState("Maharashtra");
        part(1, 84.75, null, null, null);
        Invoice inv = new Invoice();
        service.populateFromJobCard(inv, card, profile);
        assertEquals(100.00, inv.getLineItems().get(0).getTotalAmount());
        assertEquals(15.25, inv.getTotalTaxAmount());
        assertEquals(100.00, inv.getGrandTotal());
    }

    @Test
    void regenerationNeverWipesUploadedValuesWithNullSources() {
        card.getCustomer().setCustomerGstin(null);
        card.getCustomer().setFatherName(null);
        card.getVehicle().setInsuranceCompany(null);
        card.getVehicle().setInsuranceExpiryDate(null);
        card.setServiceType(null);
        part(1, 100, null, null, null);
        Invoice inv = new Invoice();
        inv.setInsuranceCompany("NATIONAL INSURANCE CO LTD");
        inv.setInsuranceType("Comprehensive");
        inv.setInsuranceExpiryDate("31/03/2027");
        inv.setAccountCode("1-TEST001");
        inv.setCustomerGstin("20AAHCV4167F1ZI");
        inv.setCustomerPan("AAHCV4167F");
        inv.setWarrantyExpired("N");
        inv.setNextServiceDate("30/03/2027");
        inv.setServiceType("Paid Service");
        inv.setPlaceOfSupply("20-Jharkhand");
        inv.setPreparedBy("SONI KUMARI");
        inv.setOriginalJobCardNumber("JC-HilMot-KP1-2627-001093");
        service.populateFromJobCard(inv, card, null);
        assertEquals("NATIONAL INSURANCE CO LTD", inv.getInsuranceCompany());
        assertEquals("Comprehensive", inv.getInsuranceType());
        assertEquals("31/03/2027", inv.getInsuranceExpiryDate());
        assertEquals("1-TEST001", inv.getAccountCode());
        assertEquals("20AAHCV4167F1ZI", inv.getCustomerGstin());
        assertEquals("AAHCV4167F", inv.getCustomerPan());
        assertEquals("N", inv.getWarrantyExpired());
        assertEquals("30/03/2027", inv.getNextServiceDate());
        assertEquals("Paid Service", inv.getServiceType());
        assertEquals("20-Jharkhand", inv.getPlaceOfSupply());
        assertEquals("SONI KUMARI", inv.getPreparedBy());
        assertEquals("JC-HilMot-KP1-2627-001093", inv.getOriginalJobCardNumber());
    }

    @Test
    void originalJobCardNumberPrefersExternalThenExistingThenInternal() {
        card.setJobCardNumber("JC-INT-1");
        Invoice fresh = new Invoice();
        service.populateFromJobCard(fresh, card, null);
        assertEquals("JC-INT-1", fresh.getOriginalJobCardNumber());

        Invoice existing = new Invoice();
        existing.setOriginalJobCardNumber("DMS-9");
        service.populateFromJobCard(existing, card, null);
        assertEquals("DMS-9", existing.getOriginalJobCardNumber());

        card.setExternalJobCardNumber("EXT-5");
        service.populateFromJobCard(existing, card, null);
        assertEquals("EXT-5", existing.getOriginalJobCardNumber());
    }

    @Test
    void dealerAddressIsSingleLineCommaJoined() {
        profile.setAddressLine1("KANDARBERYA");
        profile.setCity("CHANDIL");
        profile.setDistrict("SARAIKELA-KHARSAWAN");
        profile.setState("Jharkhand");
        profile.setPincode("832404");
        assertEquals("KANDARBERYA, CHANDIL, SARAIKELA-KHARSAWAN, JH, India, 832404", InvoiceService.dealerAddress(profile));
    }
}
