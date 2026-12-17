using QuestPDF.Fluent;
using QuestPDF.Helpers;
using QuestPDF.Infrastructure;
using OnboardingDiary.Api.Entities;
using TaskStatus = OnboardingDiary.Api.Entities.TaskStatus;

namespace OnboardingDiary.Api.Services;

/// <summary>A4 PDF report built with QuestPDF.</summary>
public static class PdfReportWriter
{
    private const string Primary = "#3457DC";
    private const string Muted = "#6B7280";
    private const string Border = "#D1D5DB";

    public static byte[] Write(ReportData d) => Document.Create(doc => doc.Page(page =>
    {
        page.Size(PageSizes.A4);
        page.Margin(32);
        page.DefaultTextStyle(t => t.FontSize(9));

        page.Header().PaddingBottom(12).Column(col =>
        {
            col.Item().Text("Onboarding Diary Report").FontSize(16).Bold().FontColor(Primary);
            col.Item().Text($"{d.Type} report").Bold();
            col.Item().Text($"{d.Recruit.FullName} · {d.Recruit.Department} · started {d.Recruit.StartDate:yyyy-MM-dd}");
            col.Item().Text($"Manager: {d.Recruit.Manager?.FullName ?? "Unassigned"}");
            col.Item().Text($"Period {d.From:yyyy-MM-dd} to {d.To:yyyy-MM-dd} · generated {d.GeneratedAt:yyyy-MM-dd HH:mm} UTC by {d.GeneratedBy}")
                .FontColor(Muted);
        });

        page.Content().Column(col =>
        {
            col.Spacing(14);
            col.Item().Text(Summary(d)).Bold();

            if (d.IncludesTasks)
                Section(col, "Tasks", ["Date", "Title", "Category", "Status", "Priority"], [1.1f, 3, 1.3f, 1.3f, 1],
                    d.Tasks.Select(t => new[] { t.Date.ToString("yyyy-MM-dd"), WithDetails(t.Title, t.Description), t.Category.ToString(), t.Status.ToString(), t.Priority.ToString() }));
            if (d.IncludesIssues)
                Section(col, "Issues", ["Date", "Title", "Severity", "Status", "Resolution"], [1.1f, 2.5f, 1, 1.1f, 2.5f],
                    d.Issues.Select(i => new[] { i.Date.ToString("yyyy-MM-dd"), WithDetails(i.Title, i.Description), i.Severity.ToString(), i.Status.ToString(), i.ResolutionNotes ?? "" }));
            if (d.IncludesFeedback)
                Section(col, "Feedback", ["Date", "Subject", "Type", "Details"], [1.1f, 2, 1, 4],
                    d.Feedback.Select(f => new[] { f.Date.ToString("yyyy-MM-dd"), f.Subject, f.Type.ToString(), f.Details }));
        });

        page.Footer().AlignCenter().Text(t =>
        {
            t.Span("Page ").FontColor(Muted);
            t.CurrentPageNumber();
            t.Span(" of ").FontColor(Muted);
            t.TotalPages();
        });
    })).GeneratePdf();

    private static string WithDetails(string title, string? description) =>
        string.IsNullOrWhiteSpace(description) ? title : $"{title}\n{description}";

    private static string Summary(ReportData d)
    {
        var parts = new List<string>();
        if (d.IncludesTasks)
        {
            var done = d.Tasks.Count(t => t.Status == TaskStatus.Completed);
            parts.Add($"{d.Tasks.Count} tasks ({(d.Tasks.Count == 0 ? 0 : (int)Math.Round(100.0 * done / d.Tasks.Count))}% completed)");
        }
        if (d.IncludesIssues)
            parts.Add($"{d.Issues.Count} issues ({d.Issues.Count(i => i.Status is IssueStatus.Open or IssueStatus.InProgress)} open)");
        if (d.IncludesFeedback)
            parts.Add($"{d.Feedback.Count} feedback entries");
        return string.Join(" · ", parts);
    }

    private static void Section(ColumnDescriptor col, string title, string[] headers, float[] widths, IEnumerable<string[]> rows)
    {
        var list = rows.ToList();
        col.Item().Column(section =>
        {
            section.Item().PaddingBottom(4).Text(title).FontSize(12).Bold();
            if (list.Count == 0)
            {
                section.Item().Text("No entries in this period.").Italic().FontColor(Muted);
                return;
            }
            section.Item().Table(table =>
            {
                table.ColumnsDefinition(c => { foreach (var w in widths) c.RelativeColumn(w); });
                table.Header(h =>
                {
                    foreach (var header in headers)
                        h.Cell().Background(Primary).Padding(4).Text(header).FontColor(Colors.White).Bold();
                });
                foreach (var row in list)
                    foreach (var cell in row)
                        table.Cell().BorderBottom(0.5f).BorderColor(Border).Padding(4).Text(cell);
            });
        });
    }
}
