using Microsoft.EntityFrameworkCore;
using OnboardingDiary.Api.Data;
using OnboardingDiary.Api.Entities;

namespace OnboardingDiary.Api.Services;

public enum ReportType { Tasks, Issues, Feedback, Combined }
public enum ReportFormat { Pdf, Csv }

public sealed record ReportData(
    User Recruit, ReportType Type, DateOnly From, DateOnly To, DateTime GeneratedAt, string GeneratedBy,
    IReadOnlyList<TaskEntry> Tasks, IReadOnlyList<Issue> Issues, IReadOnlyList<Feedback> Feedback)
{
    public bool IncludesTasks => Type is ReportType.Tasks or ReportType.Combined;
    public bool IncludesIssues => Type is ReportType.Issues or ReportType.Combined;
    public bool IncludesFeedback => Type is ReportType.Feedback or ReportType.Combined;
}

/// <summary>Loads report rows. Notes are never included in reports.</summary>
public class ReportService(AppDbContext db)
{
    public async Task<ReportData> LoadAsync(User recruit, ReportType type, DateOnly from, DateOnly to, string generatedBy)
    {
        async Task<List<T>> Load<T>(bool include) where T : DiaryEntry => !include ? [] :
            await db.Set<T>().Where(e => e.UserId == recruit.Id && e.Date >= from && e.Date <= to)
                .OrderBy(e => e.Date).ThenBy(e => e.Id).ToListAsync();

        var data = new ReportData(recruit, type, from, to, DateTime.UtcNow, generatedBy, [], [], []);
        return data with
        {
            Tasks = await Load<TaskEntry>(data.IncludesTasks),
            Issues = await Load<Issue>(data.IncludesIssues),
            Feedback = await Load<Feedback>(data.IncludesFeedback),
        };
    }

    public static string FileName(ReportData d, ReportFormat format)
    {
        var slug = new string(d.Recruit.FullName.ToLowerInvariant().Select(c => char.IsAsciiLetterOrDigit(c) ? c : '-').ToArray());
        slug = string.Join('-', slug.Split('-', StringSplitOptions.RemoveEmptyEntries));
        return $"onboarding-{d.Type.ToString().ToLowerInvariant()}-{slug}-{d.From:yyyyMMdd}-{d.To:yyyyMMdd}.{format.ToString().ToLowerInvariant()}";
    }
}
