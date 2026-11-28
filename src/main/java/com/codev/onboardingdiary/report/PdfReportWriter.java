package com.codev.onboardingdiary.report;

import com.codev.onboardingdiary.common.TagUtils;
import com.codev.onboardingdiary.feedback.FeedbackSentiment;
import com.codev.onboardingdiary.issue.Issue;
import com.codev.onboardingdiary.issue.IssueStatus;
import com.codev.onboardingdiary.report.ReportData.RecruitSection;
import com.codev.onboardingdiary.task.TaskStatus;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfTemplate;
import com.lowagie.text.pdf.PdfWriter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.Clock;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/** A4 PDF: header, profile, summary and one table per selected section, with "Page x of y" footers. */
@Component
public class PdfReportWriter {

    private static final Color PRIMARY = new Color(0x34, 0x57, 0xDC);
    private static final Color HEADING = new Color(0x20, 0x28, 0x42);
    private static final Color MUTED = new Color(0x5D, 0x69, 0x8D);
    private static final Color STRIPE = new Color(0xF7, 0xF9, 0xFD);
    private static final Font TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, PRIMARY);
    private static final Font H2 = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14, HEADING);
    private static final Font H3 = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, HEADING);
    private static final Font BODY = FontFactory.getFont(FontFactory.HELVETICA, 9, HEADING);
    private static final Font SMALL = FontFactory.getFont(FontFactory.HELVETICA, 8, MUTED);
    private static final Font TH = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.WHITE);
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z");

    private final ZoneId zone;

    public PdfReportWriter(Clock clock) {
        this.zone = clock.getZone();
    }

    public byte[] write(ReportData data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 40, 50);
        try {
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            writer.setPageEvent(new Footer());
            doc.addTitle(data.title());
            doc.addCreator("Onboarding Diary");
            doc.open();
            doc.add(new Paragraph("Onboarding Diary", SMALL));
            doc.add(new Paragraph(data.title(), TITLE));
            doc.add(new Paragraph("Period: " + data.from() + " to " + data.to(), BODY));
            doc.add(new Paragraph("Generated " + TIMESTAMP.format(data.generatedAt().atZone(zone)) + " by "
                    + data.generatedBy(), SMALL));
            if (data.team()) {
                teamSummary(doc, data);
            }
            for (RecruitSection r : data.recruits()) {
                recruit(doc, data, r);
            }
            if (data.recruits().isEmpty()) {
                doc.add(spaced(new Paragraph("No recruits in this report.", BODY)));
            }
        } catch (DocumentException ex) {
            throw new IllegalStateException("Could not generate PDF", ex);
        } finally {
            doc.close();
        }
        return out.toByteArray();
    }

    private void teamSummary(Document doc, ReportData data) throws DocumentException {
        doc.add(spaced(new Paragraph("Team summary", H2)));
        PdfPTable table = table(new float[]{3, 1.2f, 1.2f, 1.2f, 1.2f, 1.2f},
                "Recruit", "Tasks", "Completed", "Open issues", "Feedback", "Notes");
        int row = 0;
        for (RecruitSection r : data.recruits()) {
            addRow(table, row++, r.fullName(), num(r.tasks().size()),
                    num(r.tasks().stream().filter(t -> t.getStatus() == TaskStatus.COMPLETED).count()),
                    num(r.issues().stream().filter(Issue::isOpen).count()), num(r.feedback().size()),
                    num(r.notes().size()));
        }
        doc.add(table);
    }

    private void recruit(Document doc, ReportData data, RecruitSection r) throws DocumentException {
        if (data.team()) {
            doc.newPage();
            doc.add(new Paragraph(r.fullName(), H2));
        }
        doc.add(spaced(new Paragraph("Profile", H3)));
        PdfPTable profile = new PdfPTable(new float[]{1, 2, 1, 2});
        profile.setWidthPercentage(100);
        kv(profile, "Username", r.username());
        kv(profile, "Job title", r.jobTitle());
        kv(profile, "Department", r.department());
        kv(profile, "Start date", r.startDate() == null ? null : r.startDate().toString());
        kv(profile, "Manager", r.managerName());
        kv(profile, "", "");
        doc.add(profile);

        doc.add(spaced(new Paragraph("Summary", H3)));
        doc.add(new Paragraph(summary(data, r), BODY));

        boolean any = false;
        if (data.sections().contains(ReportSection.TASKS) && !r.tasks().isEmpty()) {
            any = true;
            doc.add(spaced(new Paragraph("Tasks", H3)));
            PdfPTable t = table(new float[]{1.3f, 3, 1.4f, 1, 1, 4}, "Date", "Title", "Status", "Priority",
                    "Minutes", "Details");
            addRows(t, r.tasks(), x -> new String[]{x.getTaskDate().toString(), x.getTitle(), x.getStatus().name(),
                    x.getPriority().name(), x.getTimeSpentMinutes() == null ? "" : num(x.getTimeSpentMinutes()),
                    withTags(x.getDescription(), x.getTags())});
            doc.add(t);
        }
        if (data.sections().contains(ReportSection.ISSUES) && !r.issues().isEmpty()) {
            any = true;
            doc.add(spaced(new Paragraph("Issues", H3)));
            PdfPTable t = table(new float[]{1.3f, 3, 1.4f, 1.2f, 1.4f, 4}, "Date", "Title", "Status", "Severity",
                    "Category", "Details");
            addRows(t, r.issues(), x -> new String[]{x.getIssueDate().toString(), x.getTitle(), x.getStatus().name(),
                    x.getSeverity().name(), x.getCategory().name(), withTags(issueDetails(x), x.getTags())});
            doc.add(t);
        }
        if (data.sections().contains(ReportSection.FEEDBACK) && !r.feedback().isEmpty()) {
            any = true;
            doc.add(spaced(new Paragraph("Feedback", H3)));
            PdfPTable t = table(new float[]{1.3f, 1.6f, 1.4f, 2, 5}, "Date", "Source", "Sentiment", "Author",
                    "Feedback");
            addRows(t, r.feedback(), x -> new String[]{x.getFeedbackDate().toString(), x.getSource().name()
                    + (x.getGivenBy() == null ? "" : " (" + x.getGivenBy() + ")"), x.getSentiment().name(),
                    x.getAuthor().getFullName(), withTags(x.getContent(), x.getTags())});
            doc.add(t);
        }
        if (data.sections().contains(ReportSection.NOTES) && !r.notes().isEmpty()) {
            any = true;
            doc.add(spaced(new Paragraph("Notes", H3)));
            PdfPTable t = table(new float[]{1.3f, 3, 7}, "Date", "Title", "Content");
            addRows(t, r.notes(), x -> new String[]{x.getNoteDate().toString(),
                    (x.isPinned() ? "[Pinned] " : "") + x.getTitle(), withTags(x.getContent(), x.getTags())});
            doc.add(t);
        }
        if (!any) {
            doc.add(spaced(new Paragraph("No entries in this period.", BODY)));
        }
    }

    private String summary(ReportData data, RecruitSection r) {
        StringBuilder sb = new StringBuilder();
        if (data.sections().contains(ReportSection.TASKS)) {
            int minutes = r.tasks().stream().mapToInt(t -> t.getTimeSpentMinutes() == null ? 0 : t.getTimeSpentMinutes()).sum();
            sb.append("Tasks: ").append(r.tasks().size());
            for (TaskStatus s : TaskStatus.values()) {
                sb.append(" | ").append(s.name()).append(' ').append(r.tasks().stream().filter(t -> t.getStatus() == s).count());
            }
            sb.append(" | Time spent: ").append(minutes / 60).append("h ").append(minutes % 60).append("m\n");
        }
        if (data.sections().contains(ReportSection.ISSUES)) {
            sb.append("Issues: ").append(r.issues().size());
            for (IssueStatus s : IssueStatus.values()) {
                sb.append(" | ").append(s.name()).append(' ').append(r.issues().stream().filter(i -> i.getStatus() == s).count());
            }
            sb.append('\n');
        }
        if (data.sections().contains(ReportSection.FEEDBACK)) {
            sb.append("Feedback: ").append(r.feedback().size());
            for (FeedbackSentiment s : FeedbackSentiment.values()) {
                sb.append(" | ").append(s.name()).append(' ').append(r.feedback().stream().filter(f -> f.getSentiment() == s).count());
            }
            sb.append('\n');
        }
        if (data.sections().contains(ReportSection.NOTES)) {
            sb.append("Notes: ").append(r.notes().size()).append('\n');
        }
        return sb.toString();
    }

    private static String issueDetails(Issue i) {
        String d = i.getDescription() == null ? "" : i.getDescription();
        return i.getResolution() == null ? d : (d.isEmpty() ? "" : d + "\n") + "Resolution: " + i.getResolution();
    }

    private static String withTags(String text, String tags) {
        String body = text == null ? "" : text;
        List<String> list = TagUtils.toList(tags);
        return list.isEmpty() ? body : body + (body.isEmpty() ? "" : "\n") + "Tags: " + String.join(", ", list);
    }

    private static PdfPTable table(float[] widths, String... headers) {
        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        table.setSpacingBefore(4);
        for (String h : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(h, TH));
            cell.setBackgroundColor(PRIMARY);
            cell.setPadding(4);
            cell.setBorderColor(PRIMARY);
            table.addCell(cell);
        }
        return table;
    }

    private static <T> void addRows(PdfPTable table, List<T> items, Function<T, String[]> mapper) {
        int row = 0;
        for (T item : items) {
            addRow(table, row++, mapper.apply(item));
        }
    }

    private static void addRow(PdfPTable table, int row, String... values) {
        for (String v : values) {
            PdfPCell cell = new PdfPCell(new Phrase(v == null ? "" : v, BODY));
            cell.setPadding(4);
            cell.setBorderColor(new Color(0xDC, 0xDF, 0xF1));
            if (row % 2 == 1) {
                cell.setBackgroundColor(STRIPE);
            }
            table.addCell(cell);
        }
    }

    private static void kv(PdfPTable table, String key, String value) {
        PdfPCell k = new PdfPCell(new Phrase(key, SMALL));
        k.setBorder(Rectangle.NO_BORDER);
        PdfPCell v = new PdfPCell(new Phrase(value == null || value.isEmpty() ? (key.isEmpty() ? "" : "—") : value, BODY));
        v.setBorder(Rectangle.NO_BORDER);
        table.addCell(k);
        table.addCell(v);
    }

    private static Paragraph spaced(Paragraph p) {
        p.setSpacingBefore(10);
        p.setSpacingAfter(2);
        return p;
    }

    private static String num(long n) {
        return Long.toString(n);
    }

    private static final class Footer extends PdfPageEventHelper {
        private PdfTemplate total;
        private BaseFont font;

        @Override
        public void onOpenDocument(PdfWriter writer, Document document) {
            total = writer.getDirectContent().createTemplate(30, 12);
            try {
                font = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte cb = writer.getDirectContent();
            String text = "Page " + writer.getPageNumber() + " of ";
            float x = (document.right() + document.left()) / 2;
            float y = document.bottom() - 25;
            float width = font.getWidthPoint(text, 8);
            cb.beginText();
            cb.setFontAndSize(font, 8);
            cb.setColorFill(MUTED);
            cb.setTextMatrix(x - width / 2, y);
            cb.showText(text);
            cb.endText();
            cb.addTemplate(total, x + width / 2, y);
        }

        @Override
        public void onCloseDocument(PdfWriter writer, Document document) {
            total.beginText();
            total.setFontAndSize(font, 8);
            total.setColorFill(MUTED);
            total.setTextMatrix(0, 0);
            total.showText(String.valueOf(writer.getPageNumber()));
            total.endText();
        }
    }
}
