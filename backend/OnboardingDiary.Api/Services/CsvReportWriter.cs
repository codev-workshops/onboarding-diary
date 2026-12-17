using System.Text;
using OnboardingDiary.Api.Entities;

namespace OnboardingDiary.Api.Services;

/// <summary>RFC 4180 CSV with UTF-8 BOM (opens correctly in Excel) and spreadsheet formula-injection guard.</summary>
public static class CsvReportWriter
{
    public static byte[] Write(ReportData d)
    {
        var sb = new StringBuilder();
        void Row(params object?[] cells) => sb.Append(string.Join(',', cells.Select(c => Escape(Format(c))))).Append("\r\n");

        switch (d.Type)
        {
            case ReportType.Tasks:
                Row("Date", "Title", "Description", "Category", "Status", "Priority");
                foreach (var t in d.Tasks) Row(t.Date, t.Title, t.Description, t.Category, t.Status, t.Priority);
                break;
            case ReportType.Issues:
                Row("Date", "Title", "Description", "Severity", "Status", "ResolutionNotes");
                foreach (var i in d.Issues) Row(i.Date, i.Title, i.Description, i.Severity, i.Status, i.ResolutionNotes);
                break;
            case ReportType.Feedback:
                Row("Date", "Subject", "Type", "Details");
                foreach (var f in d.Feedback) Row(f.Date, f.Subject, f.Type, f.Details);
                break;
            default:
                Row("EntryType", "Date", "Title", "Details", "Category/Type", "Status", "Priority/Severity", "ResolutionNotes");
                var rows = d.Tasks.Select(t => (t.Date, t.Id, Cells: new object?[] { "Task", t.Date, t.Title, t.Description, t.Category, t.Status, t.Priority, null }))
                    .Concat(d.Issues.Select(i => (i.Date, i.Id, Cells: new object?[] { "Issue", i.Date, i.Title, i.Description, null, i.Status, i.Severity, i.ResolutionNotes })))
                    .Concat(d.Feedback.Select(f => (f.Date, f.Id, Cells: new object?[] { "Feedback", f.Date, f.Subject, f.Details, f.Type, null, null, null })))
                    .OrderBy(r => r.Date).ThenBy(r => r.Id);
                foreach (var r in rows) Row(r.Cells);
                break;
        }

        return [.. Encoding.UTF8.GetPreamble(), .. Encoding.UTF8.GetBytes(sb.ToString())];
    }

    private static string Format(object? value) => value switch
    {
        null => "",
        DateOnly date => date.ToString("yyyy-MM-dd"),
        _ => value.ToString() ?? "",
    };

    public static string Escape(string value)
    {
        if (value.Length > 0 && "=+-@\t\r".Contains(value[0]))
            value = "'" + value;
        return value.IndexOfAny([',', '"', '\r', '\n']) >= 0
            ? "\"" + value.Replace("\"", "\"\"") + "\""
            : value;
    }
}
