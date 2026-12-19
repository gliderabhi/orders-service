package com.sevis.ordersservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sevis.ordersservice.model.Customer;
import com.sevis.ordersservice.model.Invoice;
import com.sevis.ordersservice.model.InvoiceLineItem;
import com.sevis.ordersservice.model.JobCard;
import com.sevis.ordersservice.model.Vehicle;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProformaPdfGeneratorTest {

    private static Invoice sample() throws Exception {
        try (InputStream in = ProformaPdfGeneratorTest.class.getResourceAsStream("/proforma/pi_sample.json")) {
            JsonNode j = new ObjectMapper().readTree(in);
            Customer c = new Customer();
            c.setName(j.at("/customer/name").asText());
            c.setPhone(j.at("/customer/phone").asText());
            c.setAddress(j.at("/customer/address").asText());
            Vehicle v = new Vehicle();
            v.setModel(j.at("/vehicle/model").asText());
            v.setRegNumber(j.at("/vehicle/reg").asText());
            v.setChassisNo(j.at("/vehicle/chassis").asText());
            JobCard jc = new JobCard();
            jc.setVehicle(v);
            jc.setCustomer(c);

            Invoice inv = new Invoice();
            inv.setJobCard(jc);
            inv.setCustomer(c);
            inv.setVehicleRegNo(v.getRegNumber());
            inv.setChassisNo(v.getChassisNo());
            inv.setKms(j.at("/vehicle/kms").asInt());
            inv.setOriginalJobCardNumber(j.at("/job/number").asText());
            inv.setJobCardDate(LocalDate.parse(j.at("/job/date").asText()));
            inv.setServiceType(j.at("/job/serviceType").asText());
            inv.setWarrantyExpired(j.at("/job/warrantyExpired").asText());
            inv.setDealerName(j.at("/dealer/name").asText());
            inv.setDealerGstin(j.at("/dealer/gstin").asText());
            inv.setPlaceOfSupply(j.get("placeOfSupply").asText());

            int n = 1;
            for (JsonNode l : j.get("lines")) {
                InvoiceLineItem li = new InvoiceLineItem();
                li.setInvoice(inv);
                li.setLineNumber(n++);
                li.setType(l.get("type").asText());
                li.setHsnCode(l.get("hsn").asText());
                li.setPartNumber(l.get("part").asText());
                li.setDescription(l.get("desc").asText());
                li.setUom(l.get("uom").isNull() ? null : l.get("uom").asText());
                li.setQuantity(l.get("qty").asDouble());
                li.setRate(l.get("rate").asDouble());
                li.setBaseAmount(l.get("base").asDouble());
                li.setDiscountAmount(0.0);
                li.setTaxableAmount(l.get("taxable").asDouble());
                li.setCgstRate(l.get("cgstRate").asDouble());
                li.setCgstAmount(l.get("cgst").asDouble());
                li.setSgstRate(l.get("sgstRate").asDouble());
                li.setSgstAmount(l.get("sgst").asDouble());
                li.setTotalAmount(l.get("total").asDouble());
                inv.getLineItems().add(li);
            }
            return inv;
        }
    }

    @Test
    void rendersTheReferenceProformaWithMatchingTotals() throws Exception {
        byte[] pdf = ProformaPdfGenerator.generate(sample(), LocalDate.of(2026, 12, 8));
        String out = System.getenv("PROFORMA_OUT");
        if (out != null) Files.write(Path.of(out), pdf);

        try (PDDocument doc = Loader.loadPDF(pdf)) {
            String text = new PDFTextStripper().getText(doc);
            assertTrue(doc.getNumberOfPages() >= 3, "pages=" + doc.getNumberOfPages());
            assertEquals(595f, doc.getPage(0).getMediaBox().getWidth(), 0.01f);
            assertTrue(text.contains("Proforma Invoice"));
            assertTrue(text.contains("Total Tax on Parts:"));
            assertTrue(text.contains("19,420.92"), "tax on parts");
            assertTrue(text.contains("15,498.00"), "tax on jobs");
            assertTrue(text.contains("193,994.07"), "sub total");
            assertTrue(text.contains("127,315.00"), "final parts");
            assertTrue(text.contains("101,598.00"), "final labour");
            assertTrue(text.contains("228,913.00"), "gross");
            assertTrue(text.contains("Rupees Two Lakh Twenty Eight Thousand Nine Hundred Thirteen Only."));
            assertTrue(text.contains("For HILL VIEW MOTORS"));
        }
    }
}
