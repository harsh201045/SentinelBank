package com.sentinelbank.compliance.report;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.FontFactory;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfWriter;

import com.sentinelbank.compliance.check.ComplianceRules;
import com.sentinelbank.compliance.check.Rule;
import com.sentinelbank.compliance.check.Violation;

/** Turns the data into a PDF. Only layout here, no decisions. */
final class PdfReport {

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ComplianceRules.ZONE);
    private static final Color INK = new Color(0x1F, 0x29, 0x37);
    private static final Color HEADER = new Color(0xE5, 0xE9, 0xF0);
    private static final Color LINE = new Color(0xC5, 0xCB, 0xD5);

    private static final Font TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 20, INK);
    private static final Font HEADING = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13, INK);
    private static final Font BOLD = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, INK);
    private static final Font TEXT = FontFactory.getFont(FontFactory.HELVETICA, 9, INK);

    private PdfReport() {
    }

    static byte[] write(ReportData data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document pdf = new Document(PageSize.A4, 42, 42, 48, 54);
        PdfWriter.getInstance(pdf, out).setPageEvent(new Footer("SentinelBank compliance report, " + data.from() + " to " + data.to()));
        pdf.addTitle("Compliance report " + data.from() + " to " + data.to());
        pdf.open();

        pdf.add(new Paragraph("Compliance Report", TITLE));
        pdf.add(text(data.from() + " to " + data.to() + ". Created " + time(data.createdAt()) + " by " + data.createdBy()
                + ". All times are Indian time."));

        heading(pdf, "Summary");
        PdfPTable summary = table(new float[] {3, 5});
        row(summary, "Open violations now", data.open().size() + " (" + high(data.open()) + " high severity)");
        row(summary, "New violations in this period", data.found().size() + " (" + high(data.found()) + " high severity)");
        row(summary, "Role changes in this period", Integer.toString(data.roleChanges().size()));
        row(summary, "Days with a check", data.checkedDays() + " of " + data.daysInPeriod());
        row(summary, "Latest check", data.latestRun() == null ? "Never"
                : time(data.latestRun().finishedAt()) + ", " + data.latestRun().employeesChecked() + " employees with access");
        row(summary, "Monitoring since", time(data.monitoringSince()));
        pdf.add(summary);

        heading(pdf, "Open violations now");
        violations(pdf, data.open());
        heading(pdf, "Violations found in this period");
        violations(pdf, data.found());

        heading(pdf, "Role changes in this period");
        if (data.roleChanges().isEmpty()) {
            pdf.add(text("None."));
        } else {
            PdfPTable changes = table(new float[] {2.4f, 3, 3, 2, 3}, "Time", "Employee", "Role", "Change", "Decided by");
            data.roleChanges().forEach(c -> row(changes, time(c.occurredAt()), c.employee(), c.role(),
                    c.type().equals("GRANTED") ? "Granted" : "Revoked", c.decidedBy()));
            pdf.add(changes);
        }

        heading(pdf, "What is checked");
        PdfPTable rules = table(new float[] {3, 1.4f, 6}, "Rule", "Severity", "Meaning");
        for (Rule rule : Rule.values()) {
            row(rules, name(rule), rule.severity(), rule.explanation());
        }
        pdf.add(rules);
        pdf.add(text("Roles that already existed at the first check are treated as approved."));
        pdf.close();
        return out.toByteArray();
    }

    private static void violations(Document pdf, List<Violation> violations) {
        if (violations.isEmpty()) {
            pdf.add(text("None."));
            return;
        }
        PdfPTable table = table(new float[] {1.4f, 2.6f, 2.4f, 4.4f, 2.2f, 2.2f},
                "Severity", "Rule", "Employee", "Details", "Found", "Resolved");
        violations.forEach(v -> row(table, v.severity(), name(v.rule()), v.employee(), v.description(),
                time(v.foundAt()), v.resolvedAt() == null ? "Open" : time(v.resolvedAt())));
        pdf.add(table);
    }

    private static PdfPTable table(float[] widths, String... headers) {
        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100);
        table.setSpacingBefore(6);
        for (String header : headers) {
            PdfPCell cell = cell(header, BOLD);
            cell.setBackgroundColor(HEADER);
            table.addCell(cell);
        }
        table.setHeaderRows(headers.length > 0 ? 1 : 0); // repeated on every page
        return table;
    }

    private static void row(PdfPTable table, String... values) {
        for (String value : values) {
            table.addCell(cell(value, TEXT));
        }
    }

    private static PdfPCell cell(String value, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(value, font));
        cell.setPadding(4);
        cell.setBorderColor(LINE);
        cell.setBorderWidth(0.5f);
        return cell;
    }

    private static void heading(Document pdf, String text) {
        Paragraph heading = new Paragraph(text, HEADING);
        heading.setSpacingBefore(16);
        pdf.add(heading);
    }

    private static Paragraph text(String text) {
        Paragraph paragraph = new Paragraph(text, TEXT);
        paragraph.setSpacingBefore(4);
        return paragraph;
    }

    /** SEPARATION_OF_DUTIES -> Separation of duties */
    private static String name(Rule rule) {
        String words = rule.name().toLowerCase().replace('_', ' ');
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    private static long high(List<Violation> violations) {
        return violations.stream().filter(v -> v.severity().equals("HIGH")).count();
    }

    private static String time(Instant instant) {
        return TIME.format(instant);
    }

    private static final class Footer extends PdfPageEventHelper {

        private final String text;

        Footer(String text) {
            this.text = text;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document pdf) {
            ColumnText.showTextAligned(writer.getDirectContent(), Element.ALIGN_LEFT, new Phrase(text, TEXT),
                    pdf.left(), 30, 0);
            ColumnText.showTextAligned(writer.getDirectContent(), Element.ALIGN_RIGHT,
                    new Phrase("Page " + writer.getPageNumber(), TEXT), pdf.right(), 30, 0);
        }
    }
}
