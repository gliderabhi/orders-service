package com.sevis.ordersservice.service;

import com.sevis.ordersservice.model.Customer;
import com.sevis.ordersservice.model.Invoice;
import com.sevis.ordersservice.model.InvoiceLineItem;
import com.sevis.ordersservice.model.JobCard;
import com.sevis.ordersservice.model.Vehicle;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class ProformaPdfGenerator {

    private static final float W = 595f;
    private static final float H = 842f;
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private static final float[] E = {
        11.63f, 26.06f, 63.38f, 100.69f, 155.14f, 181.01f, 206.89f, 227.06f, 252.94f, 284.51f,
        316.09f, 341.93f, 367.76f, 399.30f, 425.14f, 450.98f, 488.25f, 514.09f, 551.36f, 582.90f};
    private static final int COLS = 19;
    private static final float LINE_W = 0.75f;
    private static final float X_LEFT = E[0];
    private static final float X_RIGHT = E[COLS] + LINE_W;

    private static final int C_SR = 0, C_HSN = 1, C_PART = 2, C_DESC = 3, C_TYPE = 4, C_UOM = 5, C_QTY = 6,
            C_RATE = 7, C_BASE = 8, C_EXTRA = 9, C_DISC = 10, C_DISCPCT = 11, C_INS = 12, C_TAXABLE = 13,
            C_CGST_R = 14, C_CGST_A = 15, C_SGST_R = 16, C_SGST_A = 17, C_TOTAL = 18;

    private static final char LEFT = 'L', RIGHT = 'R', CENTER = 'C';
    private static final char[] ALIGN = {CENTER, LEFT, LEFT, LEFT, CENTER, CENTER, CENTER, RIGHT, RIGHT, RIGHT,
            RIGHT, RIGHT, RIGHT, RIGHT, RIGHT, RIGHT, RIGHT, RIGHT, RIGHT};
    private static final float[] CAP = {11.4f, 32.0f, 35.0f, 46.45f, 20.9f, 20.9f, 17.9f, 23.6f, 29.3f, 29.3f,
            23.5f, 23.5f, 29.2f, 23.5f, 23.5f, 35.0f, 23.5f, 35.0f, 29.2f};
    private static final boolean[] DOUBLE_STEP = new boolean[COLS];

    static {
        DOUBLE_STEP[C_PART] = true;
        DOUBLE_STEP[C_RATE] = true;
        DOUBLE_STEP[C_BASE] = true;
        DOUBLE_STEP[C_TAXABLE] = true;
        DOUBLE_STEP[C_CGST_A] = true;
        DOUBLE_STEP[C_SGST_A] = true;
        DOUBLE_STEP[C_TOTAL] = true;
    }

    private static final float BODY_SZ = 6.8f;
    private static final float LEAD = 7.835f;
    private static final float ROW_PAD = 5.26f;
    private static final float CENTER_BASE = 2.75f;
    private static final float PAD_L = 3.0f;
    private static final float PAD_R = 2.27f;
    private static final float HDR_H = 37.5f;
    private static final float TABLE_TOP_P1_GAP = 20.81f;
    private static final float TABLE_TOP_NEXT = 47.52f;
    private static final float ROWS_LIMIT = 816f;
    private static final float TOTALS_H = 232f;
    private static final float FOOT_BASE = 824.18f;

    private static final String[] HEADERS = {"Sr|No", "HSN/S|AC", "Part #", "Particulars", "Type", "UOM", "Qty",
            "Rate", "Total|Amt|(Base|Price)", "Extra|chrg", "Disc|Amt", "Disc|%", "Insura|nce|Liabili|ty %",
            "Taxa|ble|Amt", null, null, null, null, "Total|Amt|(Incl.|Taxes)"};

    private static final DecimalFormat NUM;

    static {
        NUM = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.US));
        NUM.setRoundingMode(RoundingMode.HALF_UP);
    }

    private final PDDocument doc;
    private final PDType1Font reg = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private final Invoice inv;
    private final LocalDate generatedOn;
    private PDPageContentStream cs;
    private int pageNo;
    private float tableTop;

    private ProformaPdfGenerator(PDDocument doc, Invoice inv, LocalDate generatedOn) {
        this.doc = doc;
        this.inv = inv;
        this.generatedOn = generatedOn;
    }

    public static byte[] generate(Invoice inv, LocalDate generatedOn) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            new ProformaPdfGenerator(doc, inv, generatedOn).render();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    private record Row(List<List<String>> cells, float height) {}

    private record Totals(double subTotal, double taxParts, double taxJobs, double discParts, double discJobs,
                          double finalParts, double finalJobs, double gross) {}

    private void render() throws IOException {
        List<InvoiceLineItem> items = new ArrayList<>(inv.getLineItems());
        items.sort(Comparator.comparingInt(li -> isPart(li) ? 1 : 0));
        List<Row> rows = new ArrayList<>();
        int n = 1;
        for (InvoiceLineItem li : items) rows.add(buildRow(li, n++));
        Totals t = totals(items);

        newPage();
        float y = drawFirstPageHeader();
        tableTop = y;
        drawTableHeader(y);
        y += HDR_H;
        float lastBoundary = y;
        hrule(y);
        for (Row row : rows) {
            if (y + row.height() > ROWS_LIMIT) {
                closeTable(lastBoundary);
                newPage();
                tableTop = TABLE_TOP_NEXT;
                y = tableTop;
                hrule(y);
            }
            drawRow(row, y);
            y += row.height();
            hrule(y);
            lastBoundary = y;
        }
        closeTable(lastBoundary);
        float base = lastBoundary;
        if (base + TOTALS_H > ROWS_LIMIT + 6) {
            newPage();
            base = TABLE_TOP_NEXT;
        }
        drawTotals(base, t);
        drawFooter();
        cs.close();
    }

    private void newPage() throws IOException {
        if (cs != null) {
            drawFooter();
            cs.close();
        }
        PDPage page = new PDPage(new PDRectangle(W, H));
        doc.addPage(page);
        cs = new PDPageContentStream(doc, page);
        pageNo++;
    }

    private void closeTable(float lastBoundary) throws IOException {
        for (int i = 0; i <= COLS; i++) {
            boolean notch = pageNo == 1 && (i == C_CGST_A || i == C_SGST_A);
            float top = notch ? tableTop + 13.32f : tableTop;
            fillRect(E[i], top, LINE_W, lastBoundary + LINE_W - top);
        }
    }

    private void drawFooter() throws IOException {
        String who = inv.getPreparedBy() != null ? inv.getPreparedBy() : "";
        text(reg, 7.5f, "Report Generated for " + who, 119.78f, FOOT_BASE);
        text(reg, 7.5f, "on " + generatedOn.format(DATE_FMT), 417.15f, FOOT_BASE);
    }

    private boolean interState() {
        return inv.getLineItems() != null && inv.getLineItems().stream().anyMatch(li -> z(li.getIgstAmount()) > 0);
    }

    private float drawFirstPageHeader() throws IOException {
        textCenter(bold, 12f, "Proforma Invoice", W / 2f, 81.57f);
        textCenter(reg, 8f, "Issued under GST Invoice Rules", W / 2f, 92.48f);
        textRight(reg, 7.5f, "Original   : For Recipient", 463.2f, 101.25f);
        textRight(reg, 7.5f, "Duplicate : For Supplier", 463.2f, 109.92f);

        JobCard jc = inv.getJobCard();
        Customer c = inv.getCustomer();
        Vehicle v = jc != null ? jc.getVehicle() : null;

        List<String> left = new ArrayList<>();
        left.add(c != null ? s(c.getName()) : "");
        if (c != null && notBlank(c.getFatherName())) left.add("S/O " + c.getFatherName());
        if (c != null && notBlank(c.getAddress())) left.addAll(wrapWords(c.getAddress(), 240f, reg, 7.5f));
        if (c != null && (notBlank(c.getPincode()) || notBlank(c.getState()))) {
            String st = notBlank(c.getState()) ? c.getState() + (notBlank(c.getStateCode()) ? "(" + c.getStateCode() + ")" : "") : "";
            left.add((notBlank(c.getPincode()) ? c.getPincode() + " " : "") + st);
        }
        left.add("Phone No (Res,Off,Mob): " + (c != null ? s(c.getPhone()) : ""));
        left.add("Customer GSTIN : " + (notBlank(inv.getCustomerGstin()) ? inv.getCustomerGstin()
                : c != null ? s(c.getCustomerGstin()) : ""));
        left.add("Place of Supply: " + s(inv.getPlaceOfSupply()));

        List<String> right = new ArrayList<>();
        right.add("Model : " + (v != null ? modelOf(v) : ""));
        right.add("Vehicle Regn. No : " + s(inv.getVehicleRegNo()));
        right.add("Job Card No. : " + s(inv.getOriginalJobCardNumber()));
        right.add("Job Card Date :" + (inv.getJobCardDate() != null ? inv.getJobCardDate().format(DATE_FMT) : ""));
        right.add("Service Request Type : " + serviceLabel(inv.getServiceType()));
        right.add("Chassis No : " + s(inv.getChassisNo()));
        right.add("Kms. : " + (inv.getKms() != null ? inv.getKms() : ""));
        right.add("Warranty Expired : " + s(inv.getWarrantyExpired()));
        right.add("Dealer GSTIN : " + s(inv.getDealerGstin()));
        if (notBlank(inv.getCustomerPoNumber())) {
            right.add("Customer P.O. No - Date : " + inv.getCustomerPoNumber()
                    + (inv.getCustomerPoDate() != null ? " - " + inv.getCustomerPoDate().format(DATE_FMT) : ""));
        }

        float step = 10.125f;
        float ly = 133.92f;
        for (String line : left) {
            text(reg, 7.5f, line, 15f, ly);
            ly += step;
        }
        float ry = 123.79f;
        for (String line : right) {
            text(reg, 7.5f, line, 272.10f, ry);
            ry += step;
        }
        if (inv.getServiceType() != null && inv.getServiceType().toUpperCase(Locale.ROOT).contains("AMC")) {
            textRight(bold, 12f, "AMC", 580.26f, 130.66f);
        }
        float lastBase = Math.max(ly - step, ry - step);
        return lastBase + TABLE_TOP_P1_GAP;
    }

    private void drawTableHeader(float top) throws IOException {
        hrule(top);
        hrule(top + 13.32f, E[C_CGST_R], E[C_SGST_A + 1] + LINE_W);
        float mid = top + HDR_H / 2f;
        for (int i = 0; i < COLS; i++) {
            String h = HEADERS[i];
            if (h == null) continue;
            drawCentered(bold, h.split("\\|"), (E[i] + E[i + 1]) / 2f + 0.365f, mid, 8.0625f);
        }
        float groupMid = top + 13.32f / 2f;
        drawCentered(bold, new String[]{interState() ? "IGST" : "CGST"}, (E[C_CGST_R] + E[C_CGST_A + 1]) / 2f + 0.365f, groupMid, 8.0625f);
        if (!interState()) drawCentered(bold, new String[]{"SGST/UTGST"}, (E[C_SGST_R] + E[C_SGST_A + 1]) / 2f + 0.365f, groupMid, 8.0625f);
        float subMid = top + 13.32f + (HDR_H - 13.32f) / 2f;
        for (int col : new int[]{C_CGST_R, C_SGST_R}) {
            drawCentered(bold, new String[]{"Rate", "%"}, (E[col] + E[col + 1]) / 2f + 0.365f, subMid, 8.0625f);
            drawCentered(bold, new String[]{"Amount"}, (E[col + 1] + E[col + 2]) / 2f + 0.365f, subMid, 8.0625f);
        }
    }

    private void drawCentered(PDType1Font f, String[] lines, float cx, float mid, float step) throws IOException {
        float first = mid + CENTER_BASE - (lines.length - 1) * step / 2f;
        for (int i = 0; i < lines.length; i++) {
            textCenter(f, BODY_SZ, lines[i], cx, first + i * step);
        }
    }

    private Row buildRow(InvoiceLineItem li, int sr) throws IOException {
        String[] raw = new String[COLS];
        boolean part = isPart(li);
        boolean warranty = inv.getServiceType() != null && inv.getServiceType().toUpperCase(Locale.ROOT).contains("WARRANTY");
        raw[C_SR] = String.valueOf(sr);
        raw[C_HSN] = s(li.getHsnCode());
        raw[C_PART] = s(li.getPartNumber());
        raw[C_DESC] = s(li.getDescription());
        raw[C_TYPE] = warranty ? "WARR" : "PAID";
        raw[C_UOM] = part ? (notBlank(li.getUom()) ? li.getUom() : "Each") : "";
        raw[C_QTY] = li.getQuantity() != null ? num(li.getQuantity()) : "";
        raw[C_RATE] = li.getRate() != null ? num(li.getRate()) : "";
        raw[C_BASE] = li.getBaseAmount() != null ? num(li.getBaseAmount()) : "";
        raw[C_EXTRA] = part ? "" : "0";
        raw[C_DISC] = part ? "" : num(z(li.getDiscountAmount()));
        raw[C_DISCPCT] = "";
        raw[C_INS] = "";
        raw[C_TAXABLE] = num(z(li.getTaxableAmount()));
        boolean igst = interState();
        raw[C_CGST_R] = num(z(igst ? li.getIgstRate() : li.getCgstRate()));
        raw[C_CGST_A] = num(z(igst ? li.getIgstAmount() : li.getCgstAmount()));
        raw[C_SGST_R] = igst ? "" : num(z(li.getSgstRate()));
        raw[C_SGST_A] = igst ? "" : num(z(li.getSgstAmount()));
        raw[C_TOTAL] = num(Math.round(z(li.getTotalAmount())));

        List<List<String>> cells = new ArrayList<>();
        float maxEff = 1f;
        for (int i = 0; i < COLS; i++) {
            List<String> lines = wrapChars(raw[i], CAP[i], reg, BODY_SZ);
            cells.add(lines);
            float step = DOUBLE_STEP[i] ? 2 * LEAD : LEAD;
            maxEff = Math.max(maxEff, 1f + (lines.size() - 1) * step / LEAD);
        }
        return new Row(cells, maxEff * LEAD + ROW_PAD);
    }

    private void drawRow(Row row, float top) throws IOException {
        float mid = top + row.height() / 2f;
        for (int i = 0; i < COLS; i++) {
            List<String> lines = row.cells().get(i);
            float step = DOUBLE_STEP[i] ? 2 * LEAD : LEAD;
            float first = mid + CENTER_BASE - (lines.size() - 1) * step / 2f;
            for (int j = 0; j < lines.size(); j++) {
                String t = lines.get(j);
                float base = first + j * step;
                switch (ALIGN[i]) {
                    case RIGHT -> textRight(reg, BODY_SZ, t, E[i + 1] - PAD_R, base);
                    case CENTER -> textCenter(reg, BODY_SZ, t, (E[i] + E[i + 1]) / 2f + 0.365f, base);
                    default -> text(reg, BODY_SZ, t, E[i] + PAD_L, base);
                }
            }
        }
    }

    private Totals totals(List<InvoiceLineItem> items) {
        double partsTaxable = 0, jobsTaxable = 0, taxParts = 0, taxJobs = 0, discParts = 0, discJobs = 0;
        for (InvoiceLineItem li : items) {
            double tax = z(li.getCgstAmount()) + z(li.getSgstAmount()) + z(li.getIgstAmount());
            if (isPart(li)) {
                partsTaxable += z(li.getTaxableAmount());
                taxParts += tax;
                discParts += z(li.getDiscountAmount());
            } else {
                jobsTaxable += z(li.getTaxableAmount());
                taxJobs += tax;
                discJobs += z(li.getDiscountAmount());
            }
        }
        double finalParts = Math.round(partsTaxable + taxParts);
        double finalJobs = Math.round(jobsTaxable + taxJobs);
        return new Totals(partsTaxable + jobsTaxable, taxParts, taxJobs, discParts, discJobs,
                finalParts, finalJobs, finalParts + finalJobs);
    }

    private void drawTotals(float t, Totals tot) throws IOException {
        float lx = 15f, vx = 129.26f, rl = 494.5f, rv = 580.27f;
        text(reg, 7.5f, "Total Tax on Parts:", lx, t + 16.35f);
        text(reg, 7.5f, money(tot.taxParts()), vx, t + 16.35f);
        text(reg, 7.5f, "Total Tax on Jobs:", lx, t + 28.01f);
        text(reg, 7.5f, money(tot.taxJobs()), vx, t + 28.01f);
        textRight(reg, 7.5f, "Sub Total:", rl, t + 16.35f);
        textRight(reg, 7.5f, money(tot.subTotal()), rv, t + 16.35f);
        textRight(reg, 7.5f, "Total Tax :", rl, t + 28.01f);
        textRight(reg, 7.5f, money(tot.taxParts() + tot.taxJobs()), rv, t + 28.01f);
        textRight(reg, 7.5f, "Discount on Parts :", rl, t + 39.68f);
        textRight(reg, 7.5f, "(" + money(tot.discParts()) + " )", rv, t + 39.68f);
        textRight(reg, 7.5f, "Discount on Labour :", rl, t + 51.34f);
        textRight(reg, 7.5f, "(" + money(tot.discJobs()) + " )", rv, t + 51.34f);
        text(bold, 7.5f, "Final Parts Invoice Amount :", lx, t + 63.23f);
        text(bold, 7.5f, money(tot.finalParts()), vx, t + 63.23f);
        textRight(reg, 7.5f, "Final Labour Invoice Amount :", rl, t + 63.12f);
        textRight(reg, 7.5f, money(tot.finalJobs()), rv, t + 63.12f);
        textRight(bold, 7.5f, "Gross Amount:", rl, t + 75.15f);
        textRight(bold, 7.5f, money(tot.gross()), rv, t + 75.15f);
        text(reg, 7.5f, InvoicePdfGenerator.toWords(tot.gross()), lx, t + 88.35f);
        text(bold, 7.5f, "Tax Payable Under Reverse Charge - No", lx, t + 100.24f);
        text(bold, 7.5f, "Note:", lx, t + 116.67f);
        text(reg, 7.5f, "1)  Insurance Liability % will only come for Insurance Job cards.", lx, t + 125.37f);
        fillRect(12.0f, t + 128.55f, 571.28f, LINE_W);
        textRight(bold, 7.5f, "E. & O. E", 580.19f, t + 141f);
        text(bold, 7.5f, "Terms and Conditions :", lx, t + 155.93f);
        text(reg, 7.5f, "1) Goods once sold will not be taken back or exchanged except as required by law.", lx, t + 164.63f);
        text(reg, 7.5f, "2) Only the competent courts shall have jurisdiction in any proceedings relating to this contract.", lx, t + 173.29f);
        if (notBlank(inv.getDealerName())) textRight(reg, 7.5f, "For " + inv.getDealerName(), 580.17f, t + 189.45f);
        textRight(reg, 7.5f, "__________________", 580.26f, t + 205.61f);
        textRight(reg, 7.5f, "Authorized signatory", 580.24f, t + 215.78f);
    }

    private static boolean isPart(InvoiceLineItem li) {
        return "PARTS".equalsIgnoreCase(li.getType());
    }

    private static String modelOf(Vehicle v) {
        if (notBlank(v.getModel())) return v.getModel();
        return s(v.getMake());
    }

    private static String serviceLabel(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String r = raw.trim().toUpperCase(Locale.ROOT);
        if (r.equals("ACCIDENTAL") || r.equals("ACCIDENT")) return "Accident";
        StringBuilder sb = new StringBuilder();
        for (String w : r.replace('_', ' ').split(" ")) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(w.charAt(0)).append(w.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    private static double z(Double d) {
        return d == null ? 0 : d;
    }

    private static String s(String v) {
        return v == null ? "" : v;
    }

    private static boolean notBlank(String v) {
        return v != null && !v.isBlank();
    }

    private static String num(double d) {
        return NUM.format(d);
    }

    private static String money(double d) {
        return String.format(Locale.US, "%,.2f", d);
    }

    private static String safe(String t) {
        if (t == null) return "";
        StringBuilder sb = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            sb.append(c >= 0x20 && c <= 0xFF ? c : c == '\n' || c == '\r' || c == '\t' ? ' ' : '?');
        }
        return sb.toString();
    }

    private float width(PDType1Font f, float sz, String t) throws IOException {
        return f.getStringWidth(t) / 1000f * sz;
    }

    private List<String> wrapChars(String raw, float cap, PDType1Font f, float sz) throws IOException {
        List<String> out = new ArrayList<>();
        String t = safe(raw).strip();
        StringBuilder cur = new StringBuilder();
        float w = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            float cw = width(f, sz, String.valueOf(c));
            if (w + cw > cap && cur.length() > 0) {
                out.add(cur.toString().stripTrailing());
                cur.setLength(0);
                w = 0;
                if (c == ' ') continue;
            }
            if (cur.length() == 0 && c == ' ') continue;
            cur.append(c);
            w += cw;
        }
        if (cur.length() > 0) out.add(cur.toString().stripTrailing());
        if (out.isEmpty()) out.add("");
        return out;
    }

    private List<String> wrapWords(String raw, float cap, PDType1Font f, float sz) throws IOException {
        List<String> out = new ArrayList<>();
        for (String para : raw.replace("\r", "").split("\n")) {
            StringBuilder cur = new StringBuilder();
            for (String word : safe(para).split(" ")) {
                if (word.isEmpty()) continue;
                String trial = cur.length() == 0 ? word : cur + " " + word;
                if (cur.length() > 0 && width(f, sz, trial) > cap) {
                    out.add(cur.toString());
                    cur = new StringBuilder(word);
                } else {
                    cur = new StringBuilder(trial);
                }
            }
            if (cur.length() > 0) out.add(cur.toString());
        }
        return out;
    }

    private void text(PDType1Font f, float sz, String t, float x, float topBase) throws IOException {
        String v = safe(t);
        if (v.isBlank()) return;
        cs.setNonStrokingColor(Color.BLACK);
        cs.beginText();
        cs.setFont(f, sz);
        cs.newLineAtOffset(x, H - topBase);
        cs.showText(v);
        cs.endText();
    }

    private void textRight(PDType1Font f, float sz, String t, float xRight, float topBase) throws IOException {
        String v = safe(t);
        if (v.isBlank()) return;
        text(f, sz, v, xRight - width(f, sz, v), topBase);
    }

    private void textCenter(PDType1Font f, float sz, String t, float cx, float topBase) throws IOException {
        String v = safe(t);
        if (v.isBlank()) return;
        text(f, sz, v, cx - width(f, sz, v) / 2f, topBase);
    }

    private void hrule(float topY) throws IOException {
        hrule(topY, X_LEFT, X_RIGHT);
    }

    private void hrule(float topY, float x0, float x1) throws IOException {
        fillRect(x0, topY, x1 - x0, LINE_W);
    }

    private void fillRect(float x, float topY, float w, float h) throws IOException {
        cs.setNonStrokingColor(Color.BLACK);
        cs.addRect(x, H - topY - h, w, h);
        cs.fill();
    }
}
