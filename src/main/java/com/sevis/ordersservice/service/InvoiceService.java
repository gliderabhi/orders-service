package com.sevis.ordersservice.service;

import com.sevis.common.security.Caller;
import com.sevis.ordersservice.dto.response.InvoiceDetailResponse;
import com.sevis.ordersservice.dto.response.OutstandingResponse;
import com.sevis.ordersservice.dto.request.InvoiceDetailsUpdateRequest;
import com.sevis.ordersservice.util.GstinValidator;
import com.sevis.ordersservice.util.Money;
import com.sevis.ordersservice.model.*;
import com.sevis.ordersservice.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class InvoiceService {

    private final InvoiceRepository     invoiceRepository;
    private final CustomerRepository    customerRepository;
    private final VehicleRepository     vehicleRepository;
    private final JobCardRepository     jobCardRepository;
    private final RestTemplate          restTemplate;
    private final NumberSequenceService numberSequenceService;
    private final PaymentRepository     paymentRepository;
    private final DealerProfileRepository dealerProfileRepository;

    private static final String INVENTORY_DEDUCT_URL =
            "http://inventory-service/api/stock/deduct";

    // ── Validate PDF magic bytes (%PDF) ───────────────────────────────────────
    private static boolean isPdf(byte[] bytes) {
        return bytes.length > 4
                && bytes[0] == 0x25 && bytes[1] == 0x50
                && bytes[2] == 0x44 && bytes[3] == 0x46;
    }

    // ── Upload & process invoice PDF ──────────────────────────────────────────
    @Transactional
    public InvoiceDetailResponse uploadPdf(byte[] pdfBytes, Long dealerId) {
        if (!isPdf(pdfBytes)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid file. Please upload a valid PDF invoice.");
        }

        InvoicePdfParser.ParsedInvoice parsed;
        try {
            parsed = InvoicePdfParser.parse(pdfBytes);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Failed to parse PDF: " + e.getMessage());
        }

        if (parsed.invoiceNumber() == null || parsed.invoiceNumber().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Could not extract invoice number from PDF.");
        }

        // Idempotent — return existing if already processed
        var existingInvoice = invoiceRepository.findByDealerIdAndInvoiceNumber(dealerId, parsed.invoiceNumber());
        if (existingInvoice.isPresent()) {
            return new InvoiceDetailResponse(existingInvoice.get());
        }

        // 1. Find or create customer
        Customer customer = null;
        if (parsed.customerPhone() != null && !parsed.customerPhone().isBlank()) {
            customer = customerRepository.findByDealerIdAndPhone(dealerId, parsed.customerPhone()).orElseGet(() -> {
                Customer c = new Customer();
                c.setDealerId(dealerId);
                c.setPhone(parsed.customerPhone());
                c.setName(parsed.customerName());
                c.setAddress(buildAddress(parsed));
                return customerRepository.save(c);
            });
            // Update name if not set
            if (customer.getName() == null && parsed.customerName() != null) {
                customer.setName(parsed.customerName());
            }
        }

        // 2. Find or create vehicle
        Vehicle vehicle = null;
        if (parsed.vehicleRegNo() != null && !parsed.vehicleRegNo().isBlank()) {
            final Customer finalCustomer = customer;
            vehicle = vehicleRepository.findByDealerIdAndRegNumber(dealerId, parsed.vehicleRegNo().toUpperCase()).orElseGet(() -> {
                Vehicle v = new Vehicle();
                v.setDealerId(dealerId);
                v.setRegNumber(parsed.vehicleRegNo().toUpperCase());
                v.setModel(parsed.vehicleModel());
                v.setChassisNo(parsed.chassisNo());
                if (finalCustomer != null) v.setCustomer(finalCustomer);
                return vehicleRepository.save(v);
            });
            if (vehicle.getChassisNo() == null && parsed.chassisNo() != null) {
                vehicle.setChassisNo(parsed.chassisNo());
            }
        }

        // 3. Find or create job card (always)
        final Customer finalCustomerForJc = customer;
        final Vehicle  finalVehicleForJc  = vehicle;
        JobCard jobCard;
        if (parsed.originalJobCardNumber() != null) {
            jobCard = jobCardRepository.findByExternalJobCardNumber(parsed.originalJobCardNumber())
                    .orElseGet(() -> createJobCardFromInvoice(parsed, dealerId, finalCustomerForJc, finalVehicleForJc));
            if (dealerId != null && !dealerId.equals(jobCard.getDealerId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Job card number already belongs to another dealer");
            }
        } else {
            jobCard = createJobCardFromInvoice(parsed, dealerId, finalCustomerForJc, finalVehicleForJc);
        }
        // If job card was pre-existing (not newly created as DELIVERED), update status
        if (!"DELIVERED".equals(jobCard.getStatus()) && !"CLOSED".equals(jobCard.getStatus())) {
            jobCard.setStatus("DELIVERED");
            jobCard.setDateOut(parsed.invoiceDate() != null ? parsed.invoiceDate() : LocalDate.now());
        }

        // 4. Build invoice
        Invoice invoice = new Invoice();
        invoice.setInvoiceNumber(parsed.invoiceNumber());
        invoice.setInvoiceDate(parsed.invoiceDate());
        invoice.setJobCard(jobCard);
        invoice.setCustomer(customer);
        invoice.setDealerId(dealerId);
        invoice.setDealerGstin(parsed.dealerGstin());
        invoice.setDealerPan(parsed.dealerPan());
        invoice.setDealerName(parsed.dealerName());
        invoice.setServiceType(parsed.serviceType());
        invoice.setPaymentMethod(parsed.paymentMethod());
        invoice.setOriginalJobCardNumber(parsed.originalJobCardNumber());
        invoice.setJobCardDate(parsed.jobCardDate());
        invoice.setVehicleRegNo(parsed.vehicleRegNo());
        invoice.setChassisNo(parsed.chassisNo());
        invoice.setKms(parsed.kms() > 0 ? parsed.kms() : null);
        invoice.setPlaceOfSupply(parsed.placeOfSupply());
        invoice.setPreparedBy(parsed.preparedBy());
        invoice.setPartsNetTaxableAmount(parsed.partsNetTaxableAmount());
        invoice.setTotalTaxAmount(parsed.totalTaxAmount());
        invoice.setGrandTotal(parsed.grandTotal());
        invoice.setAdjustments(parsed.adjustments());

        // 5. Line items
        for (InvoicePdfParser.LineItem li : parsed.lineItems()) {
            InvoiceLineItem item = new InvoiceLineItem();
            item.setInvoice(invoice);
            item.setLineNumber(li.lineNumber());
            item.setHsnCode(li.hsnCode());
            item.setPartNumber(li.partNumber());
            item.setDescription(li.description());
            item.setType(li.type());
            item.setQuantity(li.quantity());
            item.setRate(li.rate());
            item.setBaseAmount(li.baseAmount());
            item.setDiscountAmount(li.discountAmount());
            item.setTaxableAmount(li.taxableAmount());
            item.setCgstRate(li.cgstRate());
            item.setCgstAmount(li.cgstAmount());
            item.setSgstRate(li.sgstRate());
            item.setSgstAmount(li.sgstAmount());
            item.setTotalAmount(li.totalAmount());
            invoice.getLineItems().add(item);
        }

        Invoice saved = invoiceRepository.save(invoice);

        // 6. Deduct stock for parts with qty > 0
        deductStock(dealerId, parsed.lineItems());

        return new InvoiceDetailResponse(saved);
    }

    // ── List all invoices ─────────────────────────────────────────────────────
    @Transactional(readOnly = true)
    public List<InvoiceDetailResponse> getAll(Long dealerId, LocalDate from, LocalDate to) {
        boolean dated = (from != null || to != null);
        var list = dated
                ? (dealerId != null
                        ? invoiceRepository.findByDealerIdAndDateRange(dealerId, from, to)
                        : invoiceRepository.findByDateRange(from, to))
                : (dealerId != null
                        ? invoiceRepository.findByDealerIdOrderByInvoiceDateDesc(dealerId)
                        : invoiceRepository.findAll());
        return list.stream().map(InvoiceDetailResponse::new).toList();
    }

    // ── Fetch invoice by job card ─────────────────────────────────────────────
    @Transactional(readOnly = true)
    public List<InvoiceDetailResponse> getByJobCard(Long jobCardId, Long dealerId) {
        if (dealerId != null) {
            jobCardRepository.findById(jobCardId).ifPresent(jc -> requireOwner(jc.getDealerId(), dealerId));
        }
        return invoiceRepository.findByJobCardId(jobCardId).stream()
                .map(InvoiceDetailResponse::new).toList();
    }

    @Transactional(readOnly = true)
    public InvoiceDetailResponse getById(Long id, Long dealerId) {
        Invoice inv = findOwned(id, dealerId);
        inv.getLineItems().size(); // init lazy
        return new InvoiceDetailResponse(inv);
    }

    // ── Generate PDF ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public byte[] generatePdf(Long id, Long dealerId) {
        Invoice inv = findOwned(id, dealerId);
        inv.getLineItems().size();
        if (inv.getCustomer() != null) inv.getCustomer().getName();
        if (inv.getJobCard() != null) {
            inv.getJobCard().getJobCardNumber();
            if (inv.getJobCard().getVehicle() != null) inv.getJobCard().getVehicle().getRegNumber();
        }
        try {
            return InvoicePdfGenerator.generate(inv);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to generate PDF: " + e.getMessage());
        }
    }

    // ── Auto-update invoice if one already exists ─────────────────────────────

    @Transactional
    public void updateInvoiceIfExists(Long jobCardId, Long dealerId) {
        List<Invoice> existing = invoiceRepository.findByJobCardId(jobCardId);
        if (!existing.isEmpty() && !"CANCELLED".equals(existing.get(0).getStatus())) {
            generateOrUpdateInvoice(jobCardId, dealerId);
        }
    }

    // ── Generate / update invoice from job card ───────────────────────────────

    @Transactional
    public InvoiceDetailResponse generateOrUpdateInvoice(Long jobCardId, Long dealerId) {
        JobCard jc = jobCardRepository.findById(jobCardId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job card not found"));
        requireOwner(jc.getDealerId(), dealerId);

        // Init all lazy collections we need
        jc.getLabourItems().size();
        jc.getParts().size();
        jc.getAncillaryItems().size();
        if (jc.getCustomer() != null) jc.getCustomer().getName();
        if (jc.getVehicle() != null) jc.getVehicle().getRegNumber();
        jc.getBilling();

        // Find existing invoice (take first if multiple, which shouldn't happen)
        List<Invoice> existing = invoiceRepository.findByJobCardId(jobCardId);
        Invoice invoice = existing.isEmpty() ? new Invoice() : existing.get(0);
        boolean isNew = invoice.getId() == null;
        if (!isNew && "CANCELLED".equals(invoice.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invoice is cancelled");
        }

        if (isNew) {
            LocalDate today = LocalDate.now();
            invoice.setInvoiceNumber(numberSequenceService.nextInvoiceNumber(jc.getDealerId(), today, invoicePrefix(jc.getDealerId())));
            invoice.setInvoiceDate(today);
        } else {
            // Update date to today on re-generation if not previously set
            if (invoice.getInvoiceDate() == null) {
                invoice.setInvoiceDate(LocalDate.now());
            }
            // Clear existing line items — orphanRemoval will delete them
            invoice.getLineItems().clear();
        }

        populateFromJobCard(invoice, jc, profileOf(jc.getDealerId()));

        Invoice saved = invoiceRepository.save(invoice);
        saved.getLineItems().size(); // ensure loaded for response
        return new InvoiceDetailResponse(saved);
    }

    void populateFromJobCard(Invoice invoice, JobCard jc, DealerProfile dp) {
        invoice.setJobCard(jc);
        invoice.setCustomer(jc.getCustomer());
        invoice.setDealerId(jc.getDealerId());
        invoice.setOriginalJobCardNumber(jc.getExternalJobCardNumber() != null ? jc.getExternalJobCardNumber() : jc.getJobCardNumber());
        invoice.setJobCardDate(jc.getDateIn());
        invoice.setServiceType(jc.getServiceType());
        Vehicle vehicle = jc.getVehicle();
        if (vehicle != null) {
            invoice.setVehicleRegNo(vehicle.getRegNumber());
            invoice.setChassisNo(vehicle.getChassisNo());
            if (vehicle.getInsuranceCompany() != null) invoice.setInsuranceCompany(vehicle.getInsuranceCompany());
            if (vehicle.getInsuranceType() != null) invoice.setInsuranceType(vehicle.getInsuranceType());
            if (vehicle.getInsuranceExpiryDate() != null) {
                invoice.setInsuranceExpiryDate(vehicle.getInsuranceExpiryDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
            }
        }
        invoice.setKms(jc.getKmIn() > 0 ? jc.getKmIn() : null);

        if (dp != null) {
            if (dp.getLegalName() != null) invoice.setDealerName(dp.getLegalName());
            if (dp.getPan() != null) invoice.setDealerPan(dp.getPan());
            if (dp.getGstin() != null) invoice.setDealerGstin(dp.getGstin());
            String addr = dealerAddress(dp);
            if (addr != null) invoice.setDealerAddress(addr);
            if (dp.getCourtCity() != null) invoice.setCourtCity(dp.getCourtCity());
            if (dp.getAuthorisedSignatory() != null) invoice.setPreparedBy(dp.getAuthorisedSignatory());
        }
        if (jc.getDealerName() != null) invoice.setDealerName(jc.getDealerName());
        if (jc.getDealerPan() != null) invoice.setDealerPan(jc.getDealerPan());
        if (jc.getDealerGstin() != null) invoice.setDealerGstin(jc.getDealerGstin());
        if (jc.getPreparedBy() != null) invoice.setPreparedBy(jc.getPreparedBy());
        String dealerStateCode = dp != null && dp.getStateCode() != null ? dp.getStateCode() : GstinValidator.stateCodeOf(invoice.getDealerGstin());
        if (dealerStateCode != null) invoice.setDealerStateCode(dealerStateCode);

        if (jc.getPaymentMethod() != null) invoice.setPaymentMethod(jc.getPaymentMethod());
        if (jc.getAdjustments() != null) invoice.setAdjustments(jc.getAdjustments());
        if (jc.getWarrantyExpired() != null) invoice.setWarrantyExpired(jc.getWarrantyExpired());
        if (jc.getNextServiceDate() != null) invoice.setNextServiceDate(jc.getNextServiceDate());
        invoice.setCustomerPoNumber(jc.getCustomerPoNumber());
        invoice.setCustomerPoDate(jc.getCustomerPoDate());
        invoice.setSpecialObservations(jc.getSpecialObservations());

        Customer cust = jc.getCustomer();
        String customerStateCode = null;
        if (cust != null) {
            customerStateCode = cust.getStateCode() != null && !cust.getStateCode().isBlank()
                    ? cust.getStateCode() : GstinValidator.stateCodeOf(cust.getCustomerGstin());
            invoice.setCustomerGstin(cust.getCustomerGstin());
            invoice.setCustomerPan(cust.getPan());
            invoice.setAccountCode(cust.getAccountCode());
            invoice.setCustomerName(cust.getName());
            invoice.setCustomerFatherName(cust.getFatherName());
            invoice.setCustomerAddress(cust.getAddress());
            invoice.setCustomerBillingAddress(cust.getBillingAddress());
            invoice.setCustomerPincode(cust.getPincode());
            invoice.setCustomerState(cust.getState());
            invoice.setCustomerStateCode(customerStateCode);
            invoice.setCustomerType(cust.getCustomerType() != null ? cust.getCustomerType() : "INDIVIDUAL");
            invoice.setKeyAccountNumber(cust.getKeyAccountNumber());
            invoice.setCustomerPhone(cust.getPhone());
        }

        String pos = placeOfSupply(jc.getPlaceOfSupply(), cust, customerStateCode, dp, dealerStateCode);
        if (pos != null) invoice.setPlaceOfSupply(pos);
        String posCode = stateCodeFromPlace(invoice.getPlaceOfSupply());
        if (posCode == null) posCode = customerStateCode != null ? customerStateCode : dealerStateCode;
        boolean interState = dealerStateCode != null && posCode != null && !dealerStateCode.equals(posCode);

        int lineNo = 1;
        double labourTaxable = 0, partsTaxable = 0, ancillaryTaxable = 0;
        double cgstTotal = 0, sgstTotal = 0, igstTotal = 0;

        JobCardBilling b = jc.getBilling();
        double cgstRate = b != null ? b.getCgstRate() : 0;
        double sgstRate = b != null ? b.getSgstRate() : 0;
        double billingIgst = b != null ? b.getIgstRate() : 0;

        for (JobCardPart p : jc.getParts()) {
            InvoiceLineItem li = newLine(invoice, lineNo++);
            li.setHsnCode(p.getHsnCode());
            li.setPartNumber(p.getPartNumber());
            li.setDescription(p.getDescription());
            li.setType("PARTS");
            li.setUom(p.getUom() != null ? p.getUom() : "Each");
            li.setQuantity(p.getQuantity());
            li.setRate(p.getUnitPrice());
            applyItemFields(li, p.getDiscountPercent(), p.getCampaignDiscountPercent(), p.getExtraCharge(), p.getInsuranceLiabilityPercent(), p.getFloatFlag());
            double[] t = computeTax(li, Money.multiply(p.getQuantity(), p.getUnitPrice()),
                    p.getCgstRate() != null ? p.getCgstRate() : cgstRate,
                    p.getSgstRate() != null ? p.getSgstRate() : sgstRate, billingIgst, interState);
            partsTaxable = Money.add(partsTaxable, t[0]);
            cgstTotal = Money.add(cgstTotal, t[1]);
            sgstTotal = Money.add(sgstTotal, t[2]);
            igstTotal = Money.add(igstTotal, t[3]);
            invoice.getLineItems().add(li);
        }

        for (JobCardLabour l : jc.getLabourItems()) {
            InvoiceLineItem li = newLine(invoice, lineNo++);
            li.setPartNumber(l.getJobCode());
            li.setHsnCode(l.getHsnCode() != null ? l.getHsnCode() : "998714");
            li.setDescription(l.getDescription());
            li.setType(l.getType() != null ? l.getType() : "LABOUR");
            li.setQuantity(l.getQuantity());
            li.setRate(l.getRate());
            applyItemFields(li, l.getDiscountPercent(), l.getCampaignDiscountPercent(), l.getExtraCharge(), l.getInsuranceLiabilityPercent(), l.getFloatFlag());
            double[] t = computeTax(li, Money.multiply(l.getQuantity(), l.getRate()),
                    l.getCgstRate() != null ? l.getCgstRate() : cgstRate,
                    l.getSgstRate() != null ? l.getSgstRate() : sgstRate, billingIgst, interState);
            labourTaxable = Money.add(labourTaxable, t[0]);
            cgstTotal = Money.add(cgstTotal, t[1]);
            sgstTotal = Money.add(sgstTotal, t[2]);
            igstTotal = Money.add(igstTotal, t[3]);
            invoice.getLineItems().add(li);
        }

        for (JobCardAncillary a : jc.getAncillaryItems()) {
            InvoiceLineItem li = newLine(invoice, lineNo++);
            li.setDescription(a.getDescription());
            li.setType("ANCILLARY");
            li.setQuantity(1.0);
            li.setRate(a.getAmount());
            applyItemFields(li, null, null, null, null, null);
            double[] t = computeTax(li, a.getAmount(), cgstRate, sgstRate, billingIgst, interState);
            ancillaryTaxable = Money.add(ancillaryTaxable, t[0]);
            cgstTotal = Money.add(cgstTotal, t[1]);
            sgstTotal = Money.add(sgstTotal, t[2]);
            igstTotal = Money.add(igstTotal, t[3]);
            invoice.getLineItems().add(li);
        }

        invoice.setPartsNetTaxableAmount(partsTaxable);
        invoice.setLabourTaxableAmount(labourTaxable);
        invoice.setCgstAmount(cgstTotal);
        invoice.setSgstAmount(sgstTotal);
        invoice.setIgstAmount(igstTotal);
        invoice.setTotalTaxAmount(Money.add(cgstTotal, sgstTotal, igstTotal));
        double gross = Money.add(partsTaxable, labourTaxable, ancillaryTaxable, cgstTotal, sgstTotal, igstTotal);
        double adj = invoice.getAdjustments() != null ? invoice.getAdjustments() : 0.0;
        invoice.setGrandTotal(Money.add(gross, adj));
    }

    private static InvoiceLineItem newLine(Invoice invoice, int lineNo) {
        InvoiceLineItem li = new InvoiceLineItem();
        li.setInvoice(invoice);
        li.setLineNumber(lineNo);
        return li;
    }

    private static void applyItemFields(InvoiceLineItem li, Double disc, Double campaign, Double extra, Double insurance, String floatFlag) {
        li.setDiscountPercent(disc);
        li.setCampaignDiscountPercent(campaign);
        li.setExtraCharge(extra);
        li.setInsuranceLiabilityPercent(insurance);
        li.setFloatFlag("Y".equalsIgnoreCase(floatFlag) ? "Y" : "N");
    }

    static double[] computeTax(InvoiceLineItem li, double base, double cgstRate, double sgstRate, double billingIgst, boolean interState) {
        double discPct = (li.getDiscountPercent() != null ? li.getDiscountPercent() : 0) + (li.getCampaignDiscountPercent() != null ? li.getCampaignDiscountPercent() : 0);
        double discount = Money.percent(base, discPct);
        double extra = li.getExtraCharge() != null ? li.getExtraCharge() : 0;
        double taxable = Money.subtract(Money.add(base, extra), discount);
        li.setBaseAmount(base);
        li.setDiscountAmount(discount);
        li.setTaxableAmount(taxable);
        double cAmt = 0, sAmt = 0, iAmt = 0;
        if (interState) {
            double igstRate = Money.add(cgstRate, sgstRate);
            if (igstRate == 0) igstRate = billingIgst;
            iAmt = Money.percent(taxable, igstRate);
            li.setCgstRate(0.0);
            li.setSgstRate(0.0);
            li.setIgstRate(igstRate);
        } else {
            cAmt = Money.percent(taxable, cgstRate);
            sAmt = Money.percent(taxable, sgstRate);
            li.setCgstRate(cgstRate);
            li.setSgstRate(sgstRate);
            li.setIgstRate(0.0);
        }
        li.setCgstAmount(cAmt);
        li.setSgstAmount(sAmt);
        li.setIgstAmount(iAmt);
        li.setTotalAmount(Money.add(taxable, cAmt, sAmt, iAmt));
        return new double[]{taxable, cAmt, sAmt, iAmt};
    }

    static String placeOfSupply(String explicit, Customer cust, String customerStateCode, DealerProfile dp, String dealerStateCode) {
        if (explicit != null && !explicit.isBlank()) return explicit;
        if (customerStateCode != null) {
            String state = cust != null && cust.getState() != null && !cust.getState().isBlank() ? cust.getState().trim() : null;
            return state != null ? customerStateCode + "-" + state : customerStateCode;
        }
        if (dealerStateCode != null) {
            String state = dp != null && dp.getState() != null && !dp.getState().isBlank() ? dp.getState().trim() : null;
            return state != null ? dealerStateCode + "-" + state : dealerStateCode;
        }
        return null;
    }

    static String stateCodeFromPlace(String place) {
        if (place == null) return null;
        String p = place.trim();
        return p.length() >= 2 && Character.isDigit(p.charAt(0)) && Character.isDigit(p.charAt(1)) ? p.substring(0, 2) : null;
    }

    static String dealerAddress(DealerProfile dp) {
        List<String> lines = new ArrayList<>();
        if (dp.getAddressLine1() != null) lines.add(dp.getAddressLine1());
        if (dp.getAddressLine2() != null) lines.add(dp.getAddressLine2());
        StringBuilder loc = new StringBuilder();
        for (String part : new String[]{dp.getCity(), dp.getDistrict(), dp.getState()}) {
            if (part != null && !part.isBlank()) {
                if (loc.length() > 0) loc.append(", ");
                loc.append(part.trim());
            }
        }
        if (dp.getPincode() != null && !dp.getPincode().isBlank()) loc.append(loc.length() > 0 ? " - " : "").append(dp.getPincode().trim());
        if (loc.length() > 0) lines.add(loc.toString());
        return lines.isEmpty() ? null : String.join("\n", lines);
    }

    private String invoicePrefix(Long dealerId) {
        DealerProfile dp = profileOf(dealerId);
        return dp != null ? dp.getInvoicePrefix() : null;
    }

    private DealerProfile profileOf(Long dealerId) {
        return dealerId == null ? null : dealerProfileRepository.findByDealerId(dealerId).orElse(null);
    }

    @Transactional
    public InvoiceDetailResponse updateDetails(Long id, InvoiceDetailsUpdateRequest req, Long dealerId) {
        Invoice inv = findOwned(id, dealerId);
        if ("CANCELLED".equals(inv.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invoice is cancelled");
        }
        if (req.getGatePassNumber() != null) inv.setGatePassNumber(req.getGatePassNumber());
        if (req.getGatePassDate() != null) {
            inv.setGatePassDate(req.getGatePassDate().isBlank() ? null : parseDate(req.getGatePassDate()));
        }
        if (req.getIrn() != null) inv.setIrn(req.getIrn());
        if (req.getAckNumber() != null) inv.setAckNumber(req.getAckNumber());
        if (req.getAckDate() != null) inv.setAckDate(req.getAckDate());
        if (req.getSignedQr() != null) inv.setSignedQr(req.getSignedQr());
        inv.getLineItems().size();
        return new InvoiceDetailResponse(invoiceRepository.save(inv));
    }

    private static LocalDate parseDate(String v) {
        try {
            return LocalDate.parse(v.trim(), DateTimeFormatter.ISO_LOCAL_DATE);
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid date, expected YYYY-MM-DD: " + v);
        }
    }

    @Transactional(readOnly = true)
    public byte[] generateProformaPdf(Long jobCardId, Long dealerId) {
        JobCard jc = jobCardRepository.findById(jobCardId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job card not found"));
        requireOwner(jc.getDealerId(), dealerId);
        jc.getLabourItems().size();
        jc.getParts().size();
        jc.getAncillaryItems().size();
        if (jc.getCustomer() != null) jc.getCustomer().getName();
        if (jc.getVehicle() != null) jc.getVehicle().getRegNumber();
        jc.getBilling();

        Invoice draft = new Invoice();
        populateFromJobCard(draft, jc, profileOf(jc.getDealerId()));
        try {
            return ProformaPdfGenerator.generate(draft, LocalDate.now());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to generate proforma: " + e.getMessage());
        }
    }


    // ── Payments / outstanding / cancel ───────────────────────────────────────

    @Transactional
    public InvoiceDetailResponse recordPayment(Long invoiceId, double amount, String mode, String reference, Long dealerId) {
        Invoice inv = findOwned(invoiceId, dealerId);
        if ("CANCELLED".equals(inv.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invoice is cancelled");
        }
        if (amount <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Amount must be greater than 0");
        }
        double due = Money.subtract(inv.getGrandTotal() != null ? inv.getGrandTotal() : 0.0, paymentRepository.sumByInvoiceId(invoiceId));
        if (amount > due + 0.005) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payment exceeds outstanding balance of " + due);
        }
        Payment p = new Payment();
        p.setInvoiceId(invoiceId);
        p.setDealerId(inv.getJobCard() != null && inv.getJobCard().getDealerId() != null ? inv.getJobCard().getDealerId() : inv.getDealerId());
        p.setAmount(Money.round(amount));
        p.setMode(mode == null || mode.isBlank() ? "CASH" : mode.trim().toUpperCase());
        p.setReference(reference);
        p.setCreatedBy(currentUserId());
        paymentRepository.save(p);
        inv.getLineItems().size();
        return new InvoiceDetailResponse(inv);
    }

    @Transactional(readOnly = true)
    public List<Payment> payments(Long invoiceId, Long dealerId) {
        findOwned(invoiceId, dealerId);
        return paymentRepository.findByInvoiceIdOrderByPaidAtAsc(invoiceId);
    }

    @Transactional(readOnly = true)
    public OutstandingResponse outstanding(Long dealerId) {
        List<Invoice> invoices = invoiceRepository.findOpenForOutstanding(dealerId);
        java.util.Map<Long, Double> paid = new java.util.HashMap<>();
        if (!invoices.isEmpty()) {
            for (Object[] row : paymentRepository.sumByInvoiceIds(invoices.stream().map(Invoice::getId).toList())) {
                paid.put((Long) row[0], ((Number) row[1]).doubleValue());
            }
        }
        List<OutstandingResponse.Item> items = new ArrayList<>();
        double total = 0;
        LocalDate today = LocalDate.now();
        for (Invoice inv : invoices) {
            double grand = inv.getGrandTotal() != null ? inv.getGrandTotal() : 0.0;
            double received = paid.getOrDefault(inv.getId(), 0.0);
            if (received == 0.0 && inv.getJobCard() != null && inv.getJobCard().getBilling() != null
                    && "PAID".equalsIgnoreCase(inv.getJobCard().getBilling().getPaymentStatus())) {
                received = grand;
            }
            double balance = Money.subtract(grand, received);
            if (balance <= 0.005) continue;
            total = Money.add(total, balance);
            Customer c = inv.getCustomer();
            long age = inv.getInvoiceDate() != null ? java.time.temporal.ChronoUnit.DAYS.between(inv.getInvoiceDate(), today) : 0;
            items.add(new OutstandingResponse.Item(inv.getId(), inv.getInvoiceNumber(),
                    inv.getJobCard() != null ? inv.getJobCard().getId() : null,
                    c != null ? c.getName() : null, c != null ? c.getPhone() : null,
                    inv.getVehicleRegNo(), inv.getInvoiceDate(), grand, Money.round(received), balance, age));
        }
        return new OutstandingResponse(total, items.size(), items);
    }

    @Transactional
    public InvoiceDetailResponse cancel(Long invoiceId, String reason, Long dealerId) {
        Invoice inv = findOwned(invoiceId, dealerId);
        if ("CANCELLED".equals(inv.getStatus())) return new InvoiceDetailResponse(inv);
        if (paymentRepository.sumByInvoiceId(invoiceId) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invoice has payments recorded and cannot be cancelled");
        }
        inv.setStatus("CANCELLED");
        inv.setCancelledAt(LocalDateTime.now());
        inv.setCancelReason(reason != null && reason.length() > 500 ? reason.substring(0, 500) : reason);
        inv.getLineItems().size();
        return new InvoiceDetailResponse(inv);
    }

    private static Long currentUserId() {
        try {
            return Caller.current().userId();
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private Invoice findOwned(Long id, Long dealerId) {
        Invoice inv = invoiceRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invoice not found"));
        requireOwner(inv.getJobCard() != null && inv.getJobCard().getDealerId() != null
                ? inv.getJobCard().getDealerId() : inv.getDealerId(), dealerId);
        return inv;
    }

    private static void requireOwner(Long ownerDealerId, Long dealerId) {
        if (dealerId != null && !dealerId.equals(ownerDealerId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }
    }

    private JobCard createJobCardFromInvoice(
            InvoicePdfParser.ParsedInvoice parsed, Long dealerId,
            Customer customer, Vehicle vehicle) {

        JobCard jc = new JobCard();
        jc.setJobCardNumber(numberSequenceService.nextJobCardNumber(dealerId, LocalDate.now()));
        jc.setExternalJobCardNumber(parsed.originalJobCardNumber());
        jc.setDealerId(dealerId);
        jc.setCustomer(customer);
        jc.setVehicle(vehicle);
        jc.setServiceType(normalizeServiceType(parsed.serviceType()));
        jc.setStatus("DELIVERED");
        jc.setKmIn(parsed.kms());
        jc.setDateIn(parsed.jobCardDate() != null ? parsed.jobCardDate() : LocalDate.now());
        jc.setDateOut(parsed.invoiceDate() != null ? parsed.invoiceDate() : LocalDate.now());
        return jobCardRepository.save(jc);
    }

    private String normalizeServiceType(String raw) {
        if (raw == null) return "PERIODIC_SERVICE";
        String u = raw.toUpperCase();
        if (u.contains("FREE")) return "PERIODIC_SERVICE";
        if (u.contains("REPAIR")) return "RUNNING_REPAIR";
        if (u.contains("BODY")) return "BODYWORK";
        if (u.contains("ACCIDENTAL")) return "ACCIDENTAL";
        if (u.contains("WARRANTY")) return "WARRANTY";
        if (u.contains("INSPECTION")) return "INSPECTION";
        return "PERIODIC_SERVICE";
    }

    private String buildAddress(InvoicePdfParser.ParsedInvoice p) {
        StringBuilder sb = new StringBuilder();
        if (p.customerAddress() != null) sb.append(p.customerAddress());
        if (p.customerCity() != null) { if (sb.length() > 0) sb.append(", "); sb.append(p.customerCity()); }
        if (p.customerState() != null) { if (sb.length() > 0) sb.append(", "); sb.append(p.customerState()); }
        if (p.customerPinCode() != null) { if (sb.length() > 0) sb.append(" - "); sb.append(p.customerPinCode()); }
        return sb.length() > 0 ? sb.toString() : null;
    }

    private void deductStock(Long dealerId, List<InvoicePdfParser.LineItem> lineItems) {
        List<Map<String, Object>> deductions = new ArrayList<>();
        for (InvoicePdfParser.LineItem li : lineItems) {
            if (li.partNumber() == null || li.partNumber().isBlank()) continue;
            if (li.quantity() <= 0) continue;
            deductions.add(Map.of("partNumber", li.partNumber(), "quantity", (int) li.quantity()));
        }
        if (deductions.isEmpty()) return;

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-User-Id", String.valueOf(dealerId));
        headers.set("X-User-Role", "DEALER");
        headers.set("X-Dealer-Id", String.valueOf(dealerId));
        HttpEntity<List<Map<String, Object>>> request = new HttpEntity<>(deductions, headers);

        try {
            restTemplate.postForEntity(INVENTORY_DEDUCT_URL, request, Void.class);
        } catch (HttpClientErrorException e) {
            // Stock deduction is best-effort — log and continue
            log.warn("Stock deduction partial/failed for invoice: {}", e.getMessage());
        } catch (Exception e) {
            log.warn("Could not reach inventory-service for stock deduction: {}", e.getMessage());
        }
    }
}
