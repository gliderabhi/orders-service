package com.sevis.ordersservice.service;

import com.sevis.ordersservice.dto.request.AncillaryItemRequest;
import com.sevis.ordersservice.dto.request.BillingUpdateRequest;
import com.sevis.ordersservice.dto.request.CreateJobCardRequest;
import com.sevis.ordersservice.dto.request.JobCardDetailsUpdateRequest;
import com.sevis.ordersservice.dto.request.LabourItemRequest;
import com.sevis.ordersservice.dto.request.PartItemRequest;
import com.sevis.ordersservice.dto.response.JobCardDetailResponse;
import com.sevis.ordersservice.dto.response.JobCardSummaryResponse;
import com.sevis.ordersservice.model.*;
import com.sevis.ordersservice.repository.CustomerRepository;
import com.sevis.ordersservice.repository.DealerProfileRepository;
import com.sevis.ordersservice.util.GstinValidator;
import com.sevis.ordersservice.repository.JobCardRepository;
import com.sevis.ordersservice.repository.TechnicianRepository;
import com.sevis.ordersservice.repository.VehicleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.sevis.common.security.Caller;
import com.sevis.ordersservice.repository.JobCardStatusHistoryRepository;
import com.sevis.ordersservice.util.Money;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class JobCardService {

    private final JobCardRepository    jobCardRepository;
    private final CustomerRepository   customerRepository;
    private final VehicleRepository    vehicleRepository;
    private final TechnicianRepository technicianRepository;
    private final InvoiceService       invoiceService;
    private final NumberSequenceService numberSequenceService;
    private final StockClient          stockClient;
    private final JobCardStatusHistoryRepository statusHistoryRepository;
    private final TransactionTemplate  tx;
    private final DealerProfileRepository dealerProfileRepository;

    private static final List<String> VALID_SERVICE_TYPES =
            List.of("PERIODIC_SERVICE", "RUNNING_REPAIR", "BODYWORK", "INSPECTION", "ACCIDENTAL", "WARRANTY", "E BREAKDOWN", "E_BREAKDOWN", "BREAKDOWN");
    private static final List<String> VALID_STATUSES =
            List.of("OPEN", "IN_PROGRESS", "QUALITY_CHECK", "READY", "DELIVERED", "CLOSED");

    // ── List ──────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<JobCardSummaryResponse> getAll(Long dealerId, LocalDate from, LocalDate to) {
        List<JobCard> cards;
        boolean hasDateFilter = from != null || to != null;
        if (hasDateFilter) {
            cards = (dealerId != null)
                    ? jobCardRepository.findByDealerIdAndDateRange(dealerId, from, to)
                    : jobCardRepository.findByDateRange(from, to);
        } else {
            cards = (dealerId != null)
                    ? jobCardRepository.findByDealerIdWithSummary(dealerId)
                    : jobCardRepository.findAllByOrderByCreatedAtDesc();
        }
        return cards.stream().map(JobCardSummaryResponse::new).collect(Collectors.toList());
    }

    // ── Detail ────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public JobCardDetailResponse getById(Long id, Long dealerId) {
        JobCard jc = findOwned(id, dealerId);
        // Force-init each lazy collection separately — avoids MultipleBagFetchException
        jc.getCustomer().getName();
        jc.getVehicle().getRegNumber();
        jc.getLabourItems().size();
        jc.getParts().size();
        jc.getAncillaryItems().size();
        jc.getChecks();
        jc.getBilling();
        jc.getInvoices().size();
        return new JobCardDetailResponse(jc);
    }

    // ── Create ────────────────────────────────────────────────────────────────

    @Transactional
    public JobCardDetailResponse create(CreateJobCardRequest req, Long dealerId) {

        // Validate service type
        String st = req.getServiceType().toUpperCase();
        if (!VALID_SERVICE_TYPES.contains(st)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid serviceType. Must be one of: " + VALID_SERVICE_TYPES);
        }

        // 1. Find or create customer
        Customer customer = customerRepository.findByDealerIdAndPhone(dealerId, req.getCustomer().getPhone())
                .orElseGet(() -> {
                    Customer c = new Customer();
                    c.setDealerId(dealerId);
                    c.setPhone(req.getCustomer().getPhone());
                    c.setName(req.getCustomer().getName());
                    c.setEmail(req.getCustomer().getEmail());
                    c.setAddress(req.getCustomer().getAddress());
                    c.setCustomerGstin(req.getCustomer().getCustomerGstin());
                    c.setPan(req.getCustomer().getPan());
                    c.setAccountCode(req.getCustomer().getAccountCode());
                    c.setLoyaltyMemberNumber(req.getCustomer().getLoyaltyMemberNumber());
                    c.setLoyaltyPoints(req.getCustomer().getLoyaltyPoints());
                    c.setLoyaltyTier(req.getCustomer().getLoyaltyTier());
                    return customerRepository.save(c);
                });
        // Update name/email/address/metadata if provided and customer already existed
        if (req.getCustomer().getName() != null && !req.getCustomer().getName().isBlank()) {
            customer.setName(req.getCustomer().getName());
        }
        if (req.getCustomer().getAddress() != null) customer.setAddress(req.getCustomer().getAddress());
        if (req.getCustomer().getCustomerGstin() != null) customer.setCustomerGstin(req.getCustomer().getCustomerGstin());
        if (req.getCustomer().getPan() != null) customer.setPan(req.getCustomer().getPan());
        if (req.getCustomer().getAccountCode() != null) customer.setAccountCode(req.getCustomer().getAccountCode());
        if (req.getCustomer().getLoyaltyMemberNumber() != null) customer.setLoyaltyMemberNumber(req.getCustomer().getLoyaltyMemberNumber());
        if (req.getCustomer().getLoyaltyPoints() != null) customer.setLoyaltyPoints(req.getCustomer().getLoyaltyPoints());
        if (req.getCustomer().getLoyaltyTier() != null) customer.setLoyaltyTier(req.getCustomer().getLoyaltyTier());
        var cu = req.getCustomer();
        if (cu.getFatherName() != null) customer.setFatherName(cu.getFatherName());
        if (cu.getCustomerType() != null && !cu.getCustomerType().isBlank()) customer.setCustomerType(cu.getCustomerType().trim().toUpperCase());
        if (cu.getPincode() != null) customer.setPincode(cu.getPincode());
        if (cu.getState() != null) customer.setState(cu.getState());
        if (cu.getStateCode() != null) customer.setStateCode(cu.getStateCode());
        if (cu.getBillingAddress() != null) customer.setBillingAddress(cu.getBillingAddress());
        if (cu.getKeyAccountNumber() != null) customer.setKeyAccountNumber(cu.getKeyAccountNumber());
        deriveStateCode(customer);

        // 2. Find or create vehicle
        Vehicle vehicle = vehicleRepository.findByDealerIdAndRegNumber(dealerId, req.getVehicle().getRegNumber().toUpperCase())
                .orElseGet(() -> {
                    Vehicle v = new Vehicle();
                    v.setDealerId(dealerId);
                    v.setRegNumber(req.getVehicle().getRegNumber().toUpperCase());
                    v.setMake(req.getVehicle().getMake());
                    v.setModel(req.getVehicle().getModel());
                    v.setVariant(req.getVehicle().getVariant());
                    v.setYear(req.getVehicle().getYear());
                    v.setChassisNo(req.getVehicle().getChassisNo());
                    v.setEngineNo(req.getVehicle().getEngineNo());
                    v.setColor(req.getVehicle().getColor());
                    v.setFuelType(req.getVehicle().getFuelType());
                    v.setCustomer(customer);
                    return vehicleRepository.save(v);
                });

        var vd = req.getVehicle();
        if (vd.getInsuranceCompany() != null) vehicle.setInsuranceCompany(vd.getInsuranceCompany());
        if (vd.getInsuranceType() != null) vehicle.setInsuranceType(vd.getInsuranceType());
        if (vd.getInsuranceExpiryDate() != null) vehicle.setInsuranceExpiryDate(parseDate(vd.getInsuranceExpiryDate()));

        // 3. Build job card
        JobCard jc = new JobCard();
        jc.setJobCardNumber(numberSequenceService.nextJobCardNumber(dealerId, LocalDate.now(), jobCardPrefix(dealerId)));
        jc.setDealerId(dealerId);
        jc.setCustomer(customer);
        jc.setVehicle(vehicle);
        jc.setServiceType(st);
        jc.setStatus("OPEN");
        jc.setKmIn(req.getKmIn());
        jc.setCustomerComplaint(req.getCustomerComplaint());
        jc.setAdvisorName(req.getAdvisorName());
        if (req.getExternalJobCardNumber() != null && !req.getExternalJobCardNumber().isBlank()) {
            jc.setExternalJobCardNumber(req.getExternalJobCardNumber());
        }
        if (req.getDealerName() != null) jc.setDealerName(req.getDealerName());
        if (req.getDealerPan() != null) jc.setDealerPan(req.getDealerPan());
        if (req.getDealerGstin() != null) jc.setDealerGstin(req.getDealerGstin());
        if (req.getPreparedBy() != null) jc.setPreparedBy(req.getPreparedBy());
        if (req.getPlaceOfSupply() != null) jc.setPlaceOfSupply(req.getPlaceOfSupply());
        if (req.getPaymentMethod() != null) jc.setPaymentMethod(req.getPaymentMethod());
        if (req.getAdjustments() != null) jc.setAdjustments(req.getAdjustments());
        if (req.getWarrantyExpired() != null) jc.setWarrantyExpired(req.getWarrantyExpired());
        if (req.getNextServiceDate() != null) jc.setNextServiceDate(req.getNextServiceDate());
        if (req.getCustomerPoNumber() != null) jc.setCustomerPoNumber(req.getCustomerPoNumber());
        if (req.getCustomerPoDate() != null) jc.setCustomerPoDate(parseDate(req.getCustomerPoDate()));
        if (req.getSpecialObservations() != null) jc.setSpecialObservations(req.getSpecialObservations());

        if (req.getExpectedDelivery() != null && !req.getExpectedDelivery().isBlank()) {
            jc.setExpectedDelivery(LocalDate.parse(req.getExpectedDelivery(),
                    DateTimeFormatter.ISO_LOCAL_DATE));
        }

        // 4. Labour items
        double labourTotal = 0;
        for (var item : req.getLabourItems()) {
            JobCardLabour l = new JobCardLabour();
            l.setJobCard(jc);
            l.setDescription(item.getDescription());
            l.setType(item.getType() != null ? item.getType().toUpperCase() : "LABOUR");
            l.setQuantity(item.getQuantity());
            l.setRate(item.getRate());
            l.setJobCode(item.getJobCode());
            if (item.getHsnCode() != null) l.setHsnCode(item.getHsnCode());
            l.setCgstRate(item.getCgstRate());
            l.setSgstRate(item.getSgstRate());
            l.setDiscountPercent(item.getDiscountPercent());
            l.setCampaignDiscountPercent(item.getCampaignDiscountPercent());
            l.setExtraCharge(item.getExtraCharge());
            l.setInsuranceLiabilityPercent(item.getInsuranceLiabilityPercent());
            l.setFloatFlag(floatFlag(item.getFloatFlag()));
            double amount = Money.multiply(item.getQuantity(), item.getRate());
            l.setAmount(amount);
            labourTotal = Money.add(labourTotal, amount);
            jc.getLabourItems().add(l);
        }

        // 5. Parts
        double partsTotal = 0;
        for (var part : req.getParts()) {
            JobCardPart p = new JobCardPart();
            p.setJobCard(jc);
            p.setPartNumber(part.getPartNumber());
            p.setDescription(part.getDescription());
            p.setPartType(part.getPartType() != null ? part.getPartType().toUpperCase() : "OEM");
            p.setHsnCode(part.getHsnCode());
            if (part.getUom() != null) p.setUom(part.getUom());
            p.setCgstRate(part.getCgstRate());
            p.setSgstRate(part.getSgstRate());
            p.setDiscountPercent(part.getDiscountPercent());
            p.setCampaignDiscountPercent(part.getCampaignDiscountPercent());
            p.setExtraCharge(part.getExtraCharge());
            p.setInsuranceLiabilityPercent(part.getInsuranceLiabilityPercent());
            p.setFloatFlag(floatFlag(part.getFloatFlag()));
            p.setQuantity(part.getQuantity());
            p.setUnitPrice(part.getUnitPrice());
            double total = Money.multiply(part.getQuantity(), part.getUnitPrice());
            p.setTotalPrice(total);
            partsTotal = Money.add(partsTotal, total);
            jc.getParts().add(p);
        }

        // 6. Ancillary items
        double ancillaryTotal = 0;
        for (var anc : req.getAncillaryItems()) {
            JobCardAncillary a = new JobCardAncillary();
            a.setJobCard(jc);
            a.setDescription(anc.getDescription());
            a.setAmount(anc.getAmount());
            ancillaryTotal = Money.add(ancillaryTotal, anc.getAmount());
            jc.getAncillaryItems().add(a);
        }

        // 7. Checks
        if (req.getChecks() != null) {
            JobCardChecks checks = new JobCardChecks();
            var cd = req.getChecks();
            checks.setJobCard(jc);
            checks.setFuelLevel(cd.getFuelLevel());
            checks.setTireFLPsi(cd.getTireFLPsi());
            checks.setTireRLPsi(cd.getTireRLPsi());
            checks.setTireFRPsi(cd.getTireFRPsi());
            checks.setTireRRPsi(cd.getTireRRPsi());
            checks.setTireSparePsi(cd.getTireSparePsi());
            checks.setHasToolKit(cd.isHasToolKit());
            checks.setHasStepney(cd.isHasStepney());
            checks.setHasBrochure(cd.isHasBrochure());
            checks.setHasInsurance(cd.isHasInsurance());
            checks.setHasPUC(cd.isHasPUC());
            checks.setHasRC(cd.isHasRC());
            checks.setNotes(cd.getNotes());
            jc.setChecks(checks);
        }

        // 8. Billing
        CreateJobCardRequest.BillingData bd = req.getBilling() != null
                ? req.getBilling()
                : new CreateJobCardRequest.BillingData();

        double subTotal     = Money.add(labourTotal, partsTotal, ancillaryTotal);
        double taxable      = Money.subtract(subTotal, bd.getDiscount());
        double cgstAmt      = Money.percent(taxable, bd.getCgstRate());
        double sgstAmt      = Money.percent(taxable, bd.getSgstRate());
        double igstAmt      = Money.percent(taxable, bd.getIgstRate());
        double grandTotal   = Money.add(taxable, cgstAmt, sgstAmt, igstAmt);
        double balanceDue   = Money.subtract(grandTotal, bd.getAdvanceAmount());

        JobCardBilling billing = new JobCardBilling();
        billing.setJobCard(jc);
        billing.setLabourTotal(labourTotal);
        billing.setPartsTotal(partsTotal);
        billing.setAncillaryTotal(ancillaryTotal);
        billing.setSubTotal(subTotal);
        billing.setDiscount(bd.getDiscount());
        billing.setTaxableAmount(taxable);
        billing.setCgstRate(bd.getCgstRate());
        billing.setCgstAmount(cgstAmt);
        billing.setSgstRate(bd.getSgstRate());
        billing.setSgstAmount(sgstAmt);
        billing.setIgstRate(bd.getIgstRate());
        billing.setIgstAmount(igstAmt);
        billing.setGrandTotal(grandTotal);
        billing.setAdvanceAmount(bd.getAdvanceAmount());
        billing.setBalanceDue(balanceDue);
        billing.setPaymentType(bd.getPaymentType() != null ? bd.getPaymentType() : "CASH");
        jc.setBilling(billing);

        // 9. Save (cascade persists children)
        JobCard saved = jobCardRepository.save(jc);
        recordStatus(saved.getId(), null, "OPEN");
        return new JobCardDetailResponse(saved);
    }

    // ── Status update ─────────────────────────────────────────────────────────

    @Transactional
    public JobCardDetailResponse updateStatus(Long id, String status, Long dealerId) {
        String newStatus = status.toUpperCase();
        if (!VALID_STATUSES.contains(newStatus)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid status. Must be one of: " + VALID_STATUSES);
        }
        JobCard jc = findOwned(id, dealerId);
        if ("DELIVERED".equals(newStatus) || "CLOSED".equals(newStatus)) {
            jc.setDateOut(LocalDate.now());
        }
        String previous = jc.getStatus();
        jc.setStatus(newStatus);
        JobCard saved = jobCardRepository.save(jc);
        if (!newStatus.equals(previous)) recordStatus(saved.getId(), previous, newStatus);
        return new JobCardDetailResponse(saved);
    }

    // ── Update payment ────────────────────────────────────────────────────────

    @Transactional
    public JobCardDetailResponse updatePayment(Long id, String paymentType, String paymentStatus, Long dealerId) {
        JobCard jc = findOwned(id, dealerId);
        if (!"CLOSED".equals(jc.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Payment can only be recorded for CLOSED job cards");
        }

        JobCardBilling billing = jc.getBilling();
        if (billing == null) {
            billing = new JobCardBilling();
            billing.setJobCard(jc);
            jc.setBilling(billing);
        }
        billing.setPaymentType(paymentType.toUpperCase());
        billing.setPaymentStatus(paymentStatus.toUpperCase());
        jobCardRepository.save(jc);

        // Auto-generate invoice when marked as PAID
        if ("PAID".equalsIgnoreCase(paymentStatus)) {
            invoiceService.generateOrUpdateInvoice(id, dealerId);
        }

        // Re-fetch with all collections for response
        jc.getCustomer().getName();
        jc.getVehicle().getRegNumber();
        jc.getLabourItems().size();
        jc.getParts().size();
        jc.getAncillaryItems().size();
        jc.getBilling();
        jc.getInvoices().size();
        return new JobCardDetailResponse(jc);
    }

    // ── Update tax/discount rates ─────────────────────────────────────────────

    @Transactional
    public JobCardDetailResponse updateBilling(Long id, BillingUpdateRequest req, Long dealerId) {
        JobCard jc = getForUpdate(id, dealerId);

        JobCardBilling billing = jc.getBilling();
        if (billing == null) {
            billing = new JobCardBilling();
            billing.setJobCard(jc);
            jc.setBilling(billing);
        }
        billing.setDiscount(req.getDiscount());
        billing.setCgstRate(req.getCgstRate());
        billing.setSgstRate(req.getSgstRate());
        billing.setIgstRate(req.getIgstRate());
        recalcBilling(jc);
        JobCardDetailResponse saved = new JobCardDetailResponse(jobCardRepository.save(jc));
        invoiceService.updateInvoiceIfExists(id, jc.getDealerId());
        return saved;
    }

    // ── Update tax-invoice details ────────────────────────────────────────────

    @Transactional
    public JobCardDetailResponse updateDetails(Long id, JobCardDetailsUpdateRequest req, Long dealerId) {
        JobCard jc = getForUpdate(id, dealerId);
        var c = req.getCustomer();
        if (c != null && jc.getCustomer() != null) {
            Customer cu = jc.getCustomer();
            if (c.getName() != null && !c.getName().isBlank()) cu.setName(c.getName());
            if (c.getPhone() != null && !c.getPhone().isBlank()) cu.setPhone(c.getPhone());
            if (c.getEmail() != null) cu.setEmail(c.getEmail());
            if (c.getAddress() != null) cu.setAddress(c.getAddress());
            if (c.getFatherName() != null) cu.setFatherName(c.getFatherName());
            if (c.getCustomerType() != null && !c.getCustomerType().isBlank()) cu.setCustomerType(c.getCustomerType().trim().toUpperCase());
            if (c.getCustomerGstin() != null) cu.setCustomerGstin(c.getCustomerGstin());
            if (c.getPan() != null) cu.setPan(c.getPan());
            if (c.getAccountCode() != null) cu.setAccountCode(c.getAccountCode());
            if (c.getPincode() != null) cu.setPincode(c.getPincode());
            if (c.getState() != null) cu.setState(c.getState());
            if (c.getStateCode() != null) cu.setStateCode(c.getStateCode());
            if (c.getBillingAddress() != null) cu.setBillingAddress(c.getBillingAddress());
            if (c.getKeyAccountNumber() != null) cu.setKeyAccountNumber(c.getKeyAccountNumber());
            deriveStateCode(cu);
            customerRepository.save(cu);
        }
        var v = req.getVehicle();
        if (v != null && jc.getVehicle() != null) {
            Vehicle ve = jc.getVehicle();
            if (v.getModel() != null) ve.setModel(v.getModel());
            if (v.getChassisNo() != null) ve.setChassisNo(v.getChassisNo());
            if (v.getEngineNo() != null) ve.setEngineNo(v.getEngineNo());
            if (v.getInsuranceCompany() != null) ve.setInsuranceCompany(v.getInsuranceCompany());
            if (v.getInsuranceType() != null) ve.setInsuranceType(v.getInsuranceType());
            if (v.getInsuranceExpiryDate() != null) ve.setInsuranceExpiryDate(parseDate(v.getInsuranceExpiryDate()));
            vehicleRepository.save(ve);
        }
        var j = req.getJobCard();
        if (j != null) {
            if (j.getCustomerPoNumber() != null) jc.setCustomerPoNumber(j.getCustomerPoNumber());
            if (j.getCustomerPoDate() != null) jc.setCustomerPoDate(parseDate(j.getCustomerPoDate()));
            if (j.getSpecialObservations() != null) jc.setSpecialObservations(j.getSpecialObservations());
            if (j.getPlaceOfSupply() != null) jc.setPlaceOfSupply(j.getPlaceOfSupply());
            if (j.getNextServiceDate() != null) jc.setNextServiceDate(j.getNextServiceDate());
            if (j.getWarrantyExpired() != null) jc.setWarrantyExpired(j.getWarrantyExpired());
            if (j.getPaymentMethod() != null) jc.setPaymentMethod(j.getPaymentMethod());
            if (j.getPreparedBy() != null) jc.setPreparedBy(j.getPreparedBy());
            if (j.getExternalJobCardNumber() != null && !j.getExternalJobCardNumber().isBlank()) jc.setExternalJobCardNumber(j.getExternalJobCardNumber());
        }
        JobCard saved = jobCardRepository.save(jc);
        invoiceService.updateInvoiceIfExists(id, jc.getDealerId());
        saved.getCustomer().getName();
        saved.getVehicle().getRegNumber();
        saved.getInvoices().size();
        return new JobCardDetailResponse(saved);
    }

    // ── Generate PDF bill ─────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public byte[] generatePdf(Long id, Long dealerId) {
        JobCard jc = findOwned(id, dealerId);
        jc.getCustomer().getName();
        jc.getVehicle().getRegNumber();
        jc.getLabourItems().size();
        jc.getParts().size();
        jc.getAncillaryItems().size();
        jc.getBilling();
        try {
            return JobCardPdfGenerator.generate(jc);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to generate PDF: " + e.getMessage());
        }
    }

    // ── Add / delete labour items ─────────────────────────────────────────────

    @Transactional
    public JobCardDetailResponse addLabour(Long id, LabourItemRequest req, Long dealerId) {
        JobCard jc = getForUpdate(id, dealerId);
        JobCardLabour l = new JobCardLabour();
        l.setJobCard(jc);
        l.setDescription(req.getDescription());
        l.setType(req.getType() != null ? req.getType().toUpperCase() : "LABOUR");
        if (req.getTechnicianId() != null) {
            technicianRepository.findById(req.getTechnicianId()).ifPresent(l::setTechnician);
        }
        l.setQuantity(req.getQuantity());
        l.setRate(req.getRate());
        l.setAmount(Money.multiply(req.getQuantity(), req.getRate()));
        l.setDiscountPercent(req.getDiscountPercent());
        l.setCampaignDiscountPercent(req.getCampaignDiscountPercent());
        l.setExtraCharge(req.getExtraCharge());
        l.setInsuranceLiabilityPercent(req.getInsuranceLiabilityPercent());
        l.setFloatFlag(floatFlag(req.getFloatFlag()));
        jc.getLabourItems().add(l);
        recalcBilling(jc);
        JobCardDetailResponse saved = new JobCardDetailResponse(jobCardRepository.save(jc));
        invoiceService.updateInvoiceIfExists(id, jc.getDealerId());
        return saved;
    }

    @Transactional
    public JobCardDetailResponse deleteLabour(Long id, Long labourId, Long dealerId) {
        JobCard jc = getForUpdate(id, dealerId);
        jc.getLabourItems().removeIf(l -> l.getId().equals(labourId));
        recalcBilling(jc);
        JobCardDetailResponse saved = new JobCardDetailResponse(jobCardRepository.save(jc));
        invoiceService.updateInvoiceIfExists(id, jc.getDealerId());
        return saved;
    }

    // ── Add / delete parts ────────────────────────────────────────────────────

    public JobCardDetailResponse addPart(Long id, PartItemRequest req, Long dealerId) {
        Long owner = tx.execute(status -> findOwned(id, dealerId).getDealerId());
        String refKey = StockClient.KEY_PREFIX + UUID.randomUUID();
        boolean tracked = false;
        boolean hasSku = req.getPartNumber() != null && !req.getPartNumber().isBlank();
        if (hasSku) {
            tracked = stockClient.deduct(owner, req.getPartNumber(), req.getQuantity(), refKey);
        }
        final String stockRef = !hasSku || !tracked ? StockClient.UNTRACKED : refKey;
        try {
            return tx.execute(status -> {
                JobCard jc = getForUpdate(id, dealerId);
                JobCardPart p = new JobCardPart();
                p.setJobCard(jc);
                p.setPartNumber(req.getPartNumber());
                p.setDescription(req.getDescription());
                p.setPartType(req.getPartType() != null ? req.getPartType().toUpperCase() : "OEM");
                p.setQuantity(req.getQuantity());
                p.setUnitPrice(req.getUnitPrice());
                p.setTotalPrice(Money.multiply(req.getQuantity(), req.getUnitPrice()));
                p.setStockRefKey(stockRef);
                p.setDiscountPercent(req.getDiscountPercent());
                p.setCampaignDiscountPercent(req.getCampaignDiscountPercent());
                p.setExtraCharge(req.getExtraCharge());
                p.setInsuranceLiabilityPercent(req.getInsuranceLiabilityPercent());
                p.setFloatFlag(floatFlag(req.getFloatFlag()));
                jc.getParts().add(p);
                recalcBilling(jc);
                JobCardDetailResponse saved = new JobCardDetailResponse(jobCardRepository.save(jc));
                invoiceService.updateInvoiceIfExists(id, jc.getDealerId());
                return saved;
            });
        } catch (RuntimeException e) {
            if (tracked) stockClient.restoreOrQueue(owner, req.getPartNumber(), req.getQuantity(), "restore:" + refKey);
            throw e;
        }
    }

    public JobCardDetailResponse deletePart(Long id, Long partId, Long dealerId) {
        record Removed(JobCardDetailResponse response, Long owner, String partNumber, int quantity, String stockRef) {}
        Removed removed = tx.execute(status -> {
            JobCard jc = getForUpdate(id, dealerId);
            Optional<JobCardPart> toDelete = jc.getParts().stream().filter(p -> p.getId().equals(partId)).findFirst();
            jc.getParts().removeIf(p -> p.getId().equals(partId));
            recalcBilling(jc);
            JobCardDetailResponse saved = new JobCardDetailResponse(jobCardRepository.save(jc));
            invoiceService.updateInvoiceIfExists(id, jc.getDealerId());
            return new Removed(saved, jc.getDealerId(),
                    toDelete.map(JobCardPart::getPartNumber).orElse(null),
                    toDelete.map(p -> (int) Math.round(p.getQuantity())).orElse(0),
                    toDelete.map(JobCardPart::getStockRefKey).orElse(null));
        });
        if (removed.partNumber() != null && !removed.partNumber().isBlank() && removed.quantity() > 0) {
            String ref = removed.stockRef();
            if (ref == null) {
                stockClient.restoreLegacy(removed.owner(), removed.partNumber(), removed.quantity());
            } else if (!StockClient.UNTRACKED.equals(ref)) {
                stockClient.restoreOrQueue(removed.owner(), removed.partNumber(), removed.quantity(), "restore:" + ref);
            }
        }
        return removed.response();
    }

    // ── Add / delete ancillary items ──────────────────────────────────────────

    @Transactional
    public JobCardDetailResponse addAncillary(Long id, AncillaryItemRequest req, Long dealerId) {
        JobCard jc = getForUpdate(id, dealerId);
        JobCardAncillary a = new JobCardAncillary();
        a.setJobCard(jc);
        a.setDescription(req.getDescription());
        a.setAmount(req.getAmount());
        jc.getAncillaryItems().add(a);
        recalcBilling(jc);
        JobCardDetailResponse saved = new JobCardDetailResponse(jobCardRepository.save(jc));
        invoiceService.updateInvoiceIfExists(id, jc.getDealerId());
        return saved;
    }

    @Transactional
    public JobCardDetailResponse deleteAncillary(Long id, Long ancId, Long dealerId) {
        JobCard jc = getForUpdate(id, dealerId);
        jc.getAncillaryItems().removeIf(a -> a.getId().equals(ancId));
        recalcBilling(jc);
        JobCardDetailResponse saved = new JobCardDetailResponse(jobCardRepository.save(jc));
        invoiceService.updateInvoiceIfExists(id, jc.getDealerId());
        return saved;
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private String jobCardPrefix(Long dealerId) {
        if (dealerId == null) return null;
        return dealerProfileRepository.findByDealerId(dealerId).map(DealerProfile::getJobCardPrefix).orElse(null);
    }

    private static String floatFlag(String v) {
        return v != null && "Y".equalsIgnoreCase(v.trim()) ? "Y" : "N";
    }

    private static LocalDate parseDate(String v) {
        if (v == null || v.isBlank()) return null;
        try {
            return LocalDate.parse(v.trim(), DateTimeFormatter.ISO_LOCAL_DATE);
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid date, expected YYYY-MM-DD: " + v);
        }
    }

    private static void deriveStateCode(Customer c) {
        if ((c.getStateCode() == null || c.getStateCode().isBlank()) && c.getCustomerGstin() != null) {
            String sc = GstinValidator.stateCodeOf(c.getCustomerGstin());
            if (sc != null) c.setStateCode(sc);
        }
    }

    private JobCard findOwned(Long id, Long dealerId) {
        JobCard jc = jobCardRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job card not found"));
        if (dealerId != null && !dealerId.equals(jc.getDealerId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }
        return jc;
    }

    private JobCard getForUpdate(Long id, Long dealerId) {
        JobCard jc = jobCardRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job card not found"));
        if (dealerId != null && !dealerId.equals(jc.getDealerId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }
        jc.getLabourItems().size();
        jc.getParts().size();
        jc.getAncillaryItems().size();
        return jc;
    }

    private void recalcBilling(JobCard jc) {
        double labourTotal = jc.getLabourItems().stream().mapToDouble(JobCardLabour::getAmount).reduce(0, Money::add);
        double partsTotal  = jc.getParts().stream().mapToDouble(JobCardPart::getTotalPrice).reduce(0, Money::add);
        double ancTotal    = jc.getAncillaryItems().stream().mapToDouble(JobCardAncillary::getAmount).reduce(0, Money::add);
        double subTotal    = Money.add(labourTotal, partsTotal, ancTotal);

        JobCardBilling b = jc.getBilling();
        if (b == null) {
            b = new JobCardBilling();
            b.setJobCard(jc);
            jc.setBilling(b);
        }
        double discount   = b.getDiscount();
        double taxable    = Money.subtract(subTotal, discount);
        double cgstAmt    = Money.percent(taxable, b.getCgstRate());
        double sgstAmt    = Money.percent(taxable, b.getSgstRate());
        double igstAmt    = Money.percent(taxable, b.getIgstRate());
        double grandTotal = Money.add(taxable, cgstAmt, sgstAmt, igstAmt);
        b.setLabourTotal(labourTotal);
        b.setPartsTotal(partsTotal);
        b.setAncillaryTotal(ancTotal);
        b.setSubTotal(subTotal);
        b.setTaxableAmount(taxable);
        b.setCgstAmount(cgstAmt);
        b.setSgstAmount(sgstAmt);
        b.setIgstAmount(igstAmt);
        b.setGrandTotal(grandTotal);
        b.setBalanceDue(Money.subtract(grandTotal, b.getAdvanceAmount()));
    }

    private void recordStatus(Long jobCardId, String from, String to) {
        JobCardStatusHistory h = new JobCardStatusHistory();
        h.setJobCardId(jobCardId);
        h.setFromStatus(from);
        h.setToStatus(to);
        h.setChangedBy(currentUserId());
        statusHistoryRepository.save(h);
    }

    private static Long currentUserId() {
        try {
            return Caller.current().userId();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
