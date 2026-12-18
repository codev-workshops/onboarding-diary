using Microsoft.AspNetCore.Mvc;
using OnboardingDiary.Api.Data;
using OnboardingDiary.Api.Dtos;
using OnboardingDiary.Api.Entities;
using OnboardingDiary.Api.Services;
using TaskStatus = OnboardingDiary.Api.Entities.TaskStatus;

namespace OnboardingDiary.Api.Controllers;

[Route("api/tasks")]
public class TasksController(AppDbContext db, AccessService access)
    : EntriesControllerBase<TaskEntry, TaskRequest, TaskDto>(db, access)
{
    [HttpGet]
    public Task<List<TaskDto>> List(int? recruitId, DateOnly? from, DateOnly? to, TaskCategory? category, TaskStatus? status,
        TaskDue? due, DateOnly? today) =>
        ListAsync(recruitId, from, to, q =>
        {
            if (category is not null) q = q.Where(e => e.Category == category);
            if (status is not null) q = q.Where(e => e.Status == status);
            // The client passes its local date so "today" matches the user's timezone.
            var day = today ?? DateOnly.FromDateTime(DateTime.UtcNow);
            return due switch
            {
                TaskDue.Overdue => q.Where(e => e.DueDate < day && e.Status != TaskStatus.Completed),
                TaskDue.Today => q.Where(e => e.DueDate == day),
                TaskDue.Next7Days => q.Where(e => e.DueDate >= day && e.DueDate <= day.AddDays(7)),
                TaskDue.NoDueDate => q.Where(e => e.DueDate == null),
                _ => q,
            };
        });

    protected override void Apply(TaskRequest r, TaskEntry e)
    {
        e.Date = r.Date!.Value;
        e.Title = r.Title!.Trim();
        e.Description = string.IsNullOrWhiteSpace(r.Description) ? null : r.Description.Trim();
        e.Category = r.Category!.Value;
        e.Status = r.Status!.Value;
        e.Priority = r.Priority!.Value;
        e.DueDate = r.DueDate;
    }

    protected override TaskDto ToDto(TaskEntry e) => TaskDto.From(e);
}

[Route("api/issues")]
public class IssuesController(AppDbContext db, AccessService access)
    : EntriesControllerBase<Issue, IssueRequest, IssueDto>(db, access)
{
    [HttpGet]
    public Task<List<IssueDto>> List(int? recruitId, DateOnly? from, DateOnly? to, IssueStatus? status, IssueSeverity? severity,
        IssuePriority? priority) =>
        ListAsync(recruitId, from, to, q =>
        {
            if (status is not null) q = q.Where(e => e.Status == status);
            if (severity is not null) q = q.Where(e => e.Severity == severity);
            if (priority is not null) q = q.Where(e => e.Priority == priority);
            return q;
        });

    protected override void Apply(IssueRequest r, Issue e)
    {
        e.Date = r.Date!.Value;
        e.Title = r.Title!.Trim();
        e.Description = r.Description!.Trim();
        e.Severity = r.Severity!.Value;
        e.Status = r.Status!.Value;
        e.Priority = r.Priority ?? e.Priority;
        e.ResolutionNotes = string.IsNullOrWhiteSpace(r.ResolutionNotes) ? null : r.ResolutionNotes.Trim();
    }

    protected override IssueDto ToDto(Issue e) => IssueDto.From(e);
}

[Route("api/feedback")]
public class FeedbackController(AppDbContext db, AccessService access)
    : EntriesControllerBase<Feedback, FeedbackRequest, FeedbackDto>(db, access)
{
    [HttpGet]
    public Task<List<FeedbackDto>> List(int? recruitId, DateOnly? from, DateOnly? to, FeedbackType? type) =>
        ListAsync(recruitId, from, to, q => type is null ? q : q.Where(e => e.Type == type));

    protected override void Apply(FeedbackRequest r, Feedback e)
    {
        e.Date = r.Date!.Value;
        e.Subject = r.Subject!.Trim();
        e.Type = r.Type!.Value;
        e.Details = r.Details!.Trim();
    }

    protected override FeedbackDto ToDto(Feedback e) => FeedbackDto.From(e);
}

[Route("api/notes")]
public class NotesController(AppDbContext db, AccessService access)
    : EntriesControllerBase<Note, NoteRequest, NoteDto>(db, access)
{
    [HttpGet]
    public Task<List<NoteDto>> List(int? recruitId, DateOnly? from, DateOnly? to, string? tag)
    {
        var normalized = tag?.Trim().ToLowerInvariant();
        return ListAsync(recruitId, from, to, q => string.IsNullOrEmpty(normalized)
            ? q
            : q.Where(e => ("," + e.Tags + ",").Contains("," + normalized + ",")));
    }

    protected override void Apply(NoteRequest r, Note e)
    {
        e.Date = r.Date!.Value;
        e.Title = r.Title!.Trim();
        e.Content = r.Content!.Trim();
        e.Tags = string.Join(',', r.NormalizedTags());
    }

    protected override NoteDto ToDto(Note e) => NoteDto.From(e);
}
