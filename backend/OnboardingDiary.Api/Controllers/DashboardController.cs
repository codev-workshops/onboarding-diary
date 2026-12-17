using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using OnboardingDiary.Api.Data;
using OnboardingDiary.Api.Entities;
using OnboardingDiary.Api.Services;
using TaskStatus = OnboardingDiary.Api.Entities.TaskStatus;

namespace OnboardingDiary.Api.Controllers;

public sealed record RecruitRef(int Id, string FullName);
public sealed record TaskSummary(int Total, IReadOnlyDictionary<TaskStatus, int> ByStatus);
public sealed record IssueSummary(int Total, int Open, IReadOnlyDictionary<IssueSeverity, int> BySeverity);
public sealed record OpenIssueItem(int Id, DateOnly Date, string Title, IssueSeverity Severity, IssueStatus Status);
public sealed record RecentEntry(string Kind, int Id, DateOnly Date, string Title, string? Status, DateTime CreatedAt);
public sealed record DashboardDto(RecruitRef Recruit, TaskSummary Tasks, int TaskCompletionPercent, IssueSummary Issues,
    int FeedbackCount, int NotesCount, IReadOnlyList<OpenIssueItem> OpenIssues, IReadOnlyList<RecentEntry> RecentEntries);

[ApiController]
[Route("api/dashboard")]
public class DashboardController(AppDbContext db, AccessService access) : ControllerBase
{
    private const int RecentCount = 10;
    private const int OpenIssuesCount = 5;

    [HttpGet]
    public async Task<DashboardDto> Get(int? recruitId)
    {
        var recruit = await access.ResolveRecruitAsync(recruitId);
        var id = recruit.Id;

        var tasks = await db.Tasks.Where(e => e.UserId == id).Select(e => new { e.Id, e.Date, e.Title, e.Status, e.CreatedAt }).ToListAsync();
        var issues = await db.Issues.Where(e => e.UserId == id).Select(e => new { e.Id, e.Date, e.Title, e.Severity, e.Status, e.CreatedAt }).ToListAsync();
        var feedback = await db.Feedback.Where(e => e.UserId == id).Select(e => new { e.Id, e.Date, e.Subject, e.Type, e.CreatedAt }).ToListAsync();
        var notes = await db.Notes.Where(e => e.UserId == id).Select(e => new { e.Id, e.Date, e.Title, e.CreatedAt }).ToListAsync();

        var completed = tasks.Count(t => t.Status == TaskStatus.Completed);
        var openIssues = issues.Where(i => i.Status is IssueStatus.Open or IssueStatus.InProgress).ToList();

        var recent = tasks.Select(t => new RecentEntry("Task", t.Id, t.Date, t.Title, t.Status.ToString(), t.CreatedAt))
            .Concat(issues.Select(i => new RecentEntry("Issue", i.Id, i.Date, i.Title, i.Status.ToString(), i.CreatedAt)))
            .Concat(feedback.Select(f => new RecentEntry("Feedback", f.Id, f.Date, f.Subject, f.Type.ToString(), f.CreatedAt)))
            .Concat(notes.Select(n => new RecentEntry("Note", n.Id, n.Date, n.Title, null, n.CreatedAt)))
            .OrderByDescending(e => e.Date).ThenByDescending(e => e.CreatedAt)
            .Take(RecentCount).ToList();

        return new DashboardDto(
            new RecruitRef(recruit.Id, recruit.FullName),
            new TaskSummary(tasks.Count, Enum.GetValues<TaskStatus>().ToDictionary(s => s, s => tasks.Count(t => t.Status == s))),
            tasks.Count == 0 ? 0 : (int)Math.Round(100.0 * completed / tasks.Count),
            new IssueSummary(issues.Count, openIssues.Count,
                Enum.GetValues<IssueSeverity>().ToDictionary(s => s, s => issues.Count(i => i.Severity == s))),
            feedback.Count,
            notes.Count,
            openIssues.OrderByDescending(i => i.Severity).ThenByDescending(i => i.Date).Take(OpenIssuesCount)
                .Select(i => new OpenIssueItem(i.Id, i.Date, i.Title, i.Severity, i.Status)).ToList(),
            recent);
    }
}
