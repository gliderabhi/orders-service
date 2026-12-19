package com.sevis.ordersservice.service;

import com.sevis.ordersservice.model.Invoice;
import com.sevis.ordersservice.model.InvoiceLineItem;
import com.sevis.ordersservice.util.ServiceTypeLabels;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InvoicePdfLayoutTest {

    private record Line(int page, String text, float x, float xEnd, float baseline) {}

    private static List<Line> lines(byte[] pdf) throws IOException {
        List<Line> out = new ArrayList<>();
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            float h = doc.getPage(0).getMediaBox().getHeight();
            PDFTextStripper stripper = new PDFTextStripper() {
                @Override
                protected void writeString(String text, List<TextPosition> pos) {
                    int start = 0;
                    for (int i = 1; i <= pos.size(); i++) {
                        boolean cut = i == pos.size()
                                || pos.get(i).getXDirAdj() - (pos.get(i - 1).getXDirAdj() + pos.get(i - 1).getWidthDirAdj()) > 25f;
                        if (!cut) continue;
                        List<TextPosition> seg = pos.subList(start, i);
                        TextPosition first = seg.get(0);
                        TextPosition last = seg.get(seg.size() - 1);
                        StringBuilder sb = new StringBuilder();
                        for (TextPosition p : seg) sb.append(p.getUnicode());
                        out.add(new Line(getCurrentPageNo(), sb.toString(), first.getXDirAdj(), last.getXDirAdj() + last.getWidthDirAdj(), h - first.getYDirAdj()));
                        start = i;
                    }
                }
            };
            stripper.setSortByPosition(true);
            stripper.getText(doc);
        }
        return out;
    }

    private static InvoiceLineItem item(String type, String hsn, String part, String desc, double taxable) {
        InvoiceLineItem li = new InvoiceLineItem();
        li.setType(type);
        li.setHsnCode(hsn);
        li.setPartNumber(part);
        li.setDescription(desc);
        li.setUom("PARTS".equals(type) ? "Each" : null);
        li.setQuantity(1.0);
        li.setRate(taxable);
        li.setBaseAmount(taxable);
        li.setDiscountAmount(0.0);
        li.setTaxableAmount(taxable);
        li.setCgstRate(9.0);
        li.setSgstRate(9.0);
        li.setCgstAmount(Math.round(taxable * 9) / 100.0);
        li.setSgstAmount(Math.round(taxable * 9) / 100.0);
        return li;
    }

    private static Invoice referenceInvoice() {
        Invoice inv = new Invoice();
        inv.setInvoiceNumber("IIIEKA2627001569");
        inv.setInvoiceDate(LocalDate.of(2026, 7, 31));
        inv.setDealerName("HILL VIEW MOTORS");
        inv.setDealerAddress("KANDARBERYA, CHANDIL, SARAIKELA-KHARSAWAN, JH, India, 832404");
        inv.setServiceType("RUNNING_REPAIR");
        inv.setCustomerName("TEST CUSTOMER");
        inv.getLineItems().add(item("PARTS", "8708.99.00", "SLEEVE0015", "PR. PIPE JOINT", 84.75));
        inv.getLineItems().add(item("LABOUR", "998714", "420014", "BRAKE PIPE/HOSE REPLACEMENT (1 NO.) AIR LEAKAGE ISSUE CHECK WITH AIR PIPE SOCKET CHANGE WITH REPAIR", 400.0));
        inv.getLineItems().add(item("LABOUR", "998714", "420002", "ADJUSTING ALL BRAKE SHOES (INCLUDES JACKING UP AND LOWERING THE VEHICLE) BRAKE SETTING", 300.0));
        return inv;
    }

    private static Line find(List<Line> lines, String prefix) {
        return lines.stream().filter(l -> l.text().trim().startsWith(prefix)).findFirst().orElseThrow(() -> new AssertionError(prefix));
    }

    @Test
    void totalsStartBelowTableBottomWithLongDescriptions() throws Exception {
        Invoice inv = new Invoice();
        inv.setInvoiceNumber("L-1");
        String longText = "REPLACEMENT OF FRONT SUSPENSION ASSEMBLY WITH ALIGNMENT AND BALANCING AND ROAD TEST AFTER REPAIR WORK COMPLETED";
        for (int i = 0; i < 3; i++) inv.getLineItems().add(item("LABOUR", "998714", "40000" + i, longText, 1000.0 + i));
        InvoicePdfGenerator.Rendered r = InvoicePdfGenerator.render(inv);
        List<Line> lines = lines(r.pdf());

        float bottom = r.layout().tableBottomY();
        assertTrue(r.layout().totalsPage() > r.layout().tableBottomPage() || r.layout().totalsTopY() + 8f <= bottom);

        for (String label : new String[]{"Sub Total:", "Total Tax Amount :", "Final Labour Invoice Amount :", "Parts Net Taxable Amount :"}) {
            Line l = find(lines, label);
            if (l.page() == r.layout().tableBottomPage()) {
                assertTrue(l.baseline() + 7f <= bottom, label + " baseline " + l.baseline() + " bottom " + bottom);
            } else {
                assertTrue(l.page() > r.layout().tableBottomPage(), label);
            }
        }
    }

    @Test
    void totalsLabelsAreRightAlignedNextToValuesAndShareBaselines() throws Exception {
        List<Line> lines = lines(InvoicePdfGenerator.render(referenceInvoice()).pdf());
        Line sub = find(lines, "Sub Total:");
        Line tax = find(lines, "Total Tax Amount :");
        Line fin = find(lines, "Final Labour Invoice Amount :");
        Line partsNet = find(lines, "Parts Net Taxable Amount :");
        assertEquals(sub.xEnd(), tax.xEnd(), 0.6f);
        assertEquals(sub.xEnd(), fin.xEnd(), 0.6f);
        assertTrue(615.16f - sub.xEnd() < 115f);
        assertEquals(fin.baseline(), partsNet.baseline(), 0.5f);
    }

    @Test
    void referenceInvoiceTotalsMatchTata() throws Exception {
        String t = text(InvoicePdfGenerator.generate(referenceInvoice()));
        assertTrue(t.contains("Final Parts Invoice Amount : 100.00"), t);
        assertTrue(t.contains("Final Labour Invoice Amount : 826.00"));
        assertTrue(t.contains("Total Tax Amount : 141.25"));
        assertTrue(t.contains("Grand Total : 926.00"));
        assertTrue(t.contains("@ 9% CGST on Parts: 7.63"));
        assertTrue(t.contains("100.00"));
        assertTrue(t.contains("472.00"));
        assertTrue(t.contains("354.00"));
        assertFalse(t.contains("100.01"));
    }

    @Test
    void dealerBlockIsCentredUnderIssuedLineOnOneLine() throws Exception {
        List<Line> lines = lines(InvoicePdfGenerator.render(referenceInvoice()).pdf());
        Line issued = find(lines, "Issued under GST Invoice Rules");
        Line name = find(lines, "HILL VIEW MOTORS");
        Line addr = find(lines, "KANDARBERYA, CHANDIL, SARAIKELA-KHARSAWAN, JH, India, 832404");
        assertEquals(324f, (issued.x() + issued.xEnd()) / 2f, 1f);
        assertEquals(324f, (name.x() + name.xEnd()) / 2f, 1f);
        assertEquals(324f, (addr.x() + addr.xEnd()) / 2f, 1f);
        assertTrue(name.baseline() < issued.baseline());
        assertTrue(addr.baseline() < name.baseline());
        Line orig = find(lines, "Original");
        Line dup = find(lines, "Duplicate");
        Line inv = find(lines, "Invoice No");
        Line cust = find(lines, "TEST CUSTOMER");
        assertTrue(inv.baseline() < addr.baseline() - 5f);
        assertTrue(cust.baseline() < addr.baseline() - 5f);
        assertTrue(orig.baseline() > addr.baseline() && dup.baseline() > addr.baseline());
    }

    @Test
    void serviceTypePrintsHumanLabelAndKeepsDmsLabel() throws Exception {
        assertEquals("Paid Service", ServiceTypeLabels.label("RUNNING_REPAIR"));
        assertEquals("Paid Service", ServiceTypeLabels.label("PERIODIC_SERVICE"));
        assertEquals("Accidental", ServiceTypeLabels.label("ACCIDENTAL"));
        assertEquals("Free Service", ServiceTypeLabels.label("Free Service"));
        String t = text(InvoicePdfGenerator.generate(referenceInvoice()));
        assertTrue(t.contains("Service Request Type : Paid Service"));
        assertFalse(t.contains("RUNNING REPAIR"));
        Invoice dms = referenceInvoice();
        dms.setServiceType("Free Service");
        assertTrue(text(InvoicePdfGenerator.generate(dms)).contains("Service Request Type : Free Service"));
    }

    private static void assertLeftBlockClear(byte[] pdf, String lastLeft) throws IOException {
        List<Line> all = lines(pdf).stream().filter(l -> l.page() == 1).toList();
        float tableTop = find(all, "HSN/SAC").baseline() + 23.5f;
        List<Line> right = all.stream().filter(l -> l.x() >= 300f && l.baseline() < 650f && l.baseline() > tableTop).toList();
        for (Line l : all) {
            if (l.x() >= 300f || l.baseline() > 650f || l.baseline() < tableTop) continue;
            assertTrue(l.xEnd() < 311f, l.text() + " " + l.xEnd());
            for (Line r : right) assertFalse(Math.abs(r.baseline() - l.baseline()) < 8f && r.x() < l.xEnd() && r.xEnd() > l.x(), l.text() + " vs " + r.text());
            assertTrue(l.baseline() > tableTop + 2f, l.text());
        }
        assertTrue(find(all, lastLeft).baseline() > tableTop + 6f);
    }

    private static void assertInOrder(List<Line> lines, String... prefixes) {
        float prev = Float.MAX_VALUE;
        for (String p : prefixes) {
            Line l = lines.stream().filter(x -> x.page() == 1 && x.x() < 300f && x.text().trim().startsWith(p)).findFirst().orElseThrow(() -> new AssertionError(p));
            assertTrue(l.baseline() < prev, p + " " + l.baseline() + " !< " + prev);
            prev = l.baseline();
        }
    }

    @Test
    void individualCustomerBlockFollowsTataOrder() throws Exception {
        byte[] pdf = InvoicePdfGenerator.generate(InvoicePdfGenerator.createSampleMultiInvoice());
        List<Line> lines = lines(pdf);
        assertInOrder(lines, "RAMESH KUMAR TEST", "S/O Mahesh Test", "AT- SAMPLEPUR, TESTPARA ,", "DEMOGANJ, DEMO-DISTRICT",
                "SAMPLEPUR, 825000", "Jharkhand(20)", "Phone No (Res,Off,Mob): , , 9000000002", "Customer GSTIN :", "A/C Code : 1-ABCD123", "Place of Supply: 20-Jharkhand");
        Line pan = lines.stream().filter(l -> l.page() == 1 && l.text().trim().startsWith("PAN :")).findFirst().orElseThrow();
        Line pos = find(lines, "Place of Supply");
        Line hsn = lines.stream().filter(l -> l.page() == 1 && l.text().trim().equals("HSN/SAC")).findFirst().orElseThrow();
        assertTrue(pan.baseline() < pos.baseline() - 8f);
        assertTrue(pan.baseline() > hsn.baseline() + 20f);
        assertLeftBlockClear(pdf, "Place of Supply");
    }

    @Test
    void companyCustomerBlockFollowsTataOrderAndStaysClearOfTable() throws Exception {
        byte[] pdf = InvoicePdfGenerator.generate(InvoicePdfGenerator.createSampleMultiInvoice(true));
        List<Line> lines = lines(pdf);
        assertInOrder(lines, "SAMPLE TRADERS PRIVATE LIMITED", "12 SAMPLE PARK", "DEMO-DISTRICT JAMSHEDPUR,", "JHARKHAND 831001KEY ACCOUNT100000000001,",
                "SAMPLEPUR, DEMO-DISTRICT, JH, 831001, IN", "Phone No (Res,Off,Mob): , , 9000000001", "A/C Code: A-1000001", "Account Address");
        List<Line> left = lines.stream().filter(l -> l.page() == 1 && l.x() < 300f).toList();
        long phones = left.stream().filter(l -> l.text().trim().startsWith("Phone No")).count();
        assertEquals(2, phones);
        Line acct = find(left, "Account Address");
        Line gstin = find(left, "Customer GSTIN : 20ALXPD1799D2Z1");
        Line pos = find(left, "Place of Supply: 20-Jharkhand");
        assertTrue(acct.baseline() > gstin.baseline() && gstin.baseline() > pos.baseline());
        assertTrue(left.stream().noneMatch(l -> l.text().trim().startsWith("PAN :")));
        Line hsn = lines.stream().filter(l -> l.page() == 1 && l.text().trim().equals("HSN/SAC")).findFirst().orElseThrow();
        assertTrue(pos.baseline() > hsn.baseline() + 30f);
        assertLeftBlockClear(pdf, "Place of Supply");
    }

    @Test
    void renderToDiskWhenRequested() throws Exception {
        String dir = System.getenv("INVOICE_RENDER_DIR");
        if (dir == null) return;
        Files.write(Path.of(dir, "ref3.pdf"), InvoicePdfGenerator.generate(referenceInvoice()));
        Files.write(Path.of(dir, "multi.pdf"), InvoicePdfGenerator.generate(InvoicePdfGenerator.createSampleMultiInvoice()));
        Files.write(Path.of(dir, "multi_company.pdf"), InvoicePdfGenerator.generate(InvoicePdfGenerator.createSampleMultiInvoice(true)));
    }

    private static String text(byte[] pdf) throws IOException {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(doc);
        }
    }
}
