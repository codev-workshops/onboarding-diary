using System.ComponentModel.DataAnnotations;
using System.Text.RegularExpressions;
using OnboardingDiary.Api.Entities;
using OnboardingDiary.Api.Validation;
using TaskStatus = OnboardingDiary.Api.Entities.TaskStatus;

namespace OnboardingDiary.Api.Dtos;

public sealed class TaskRequest : IValidatableObject
{
    [Required, NotAfterToday(30)] public DateOnly? Date { get; init; }
    [Required, StringLength(150)] public string? Title { get; init; }
    [StringLength(2000)] public string? Description { get; init; }
    [Required, EnumDataType(typeof(TaskCategory))] public TaskCategory? Category { get; init; }
    [Required, EnumDataType(typeof(TaskStatus))] public TaskStatus? Status { get; init; }
    [Required, EnumDataType(typeof(Priority))] public Priority? Priority { get; init; }
    public DateOnly? DueDate { get; init; }

    public IEnumerable<ValidationResult> Validate(ValidationContext context)
    {
        if (DueDate < Date)
            yield return new ValidationResult("Due date can't be before the task date.", ["dueDate"]);
    }
}

public sealed record TaskDto(int Id, int UserId, DateOnly Date, string Title, string? Description,
    TaskCategory Category, TaskStatus Status, Priority Priority, DateOnly? DueDate, DateTime CreatedAt, DateTime UpdatedAt)
{
    public static TaskDto From(TaskEntry e) =>
        new(e.Id, e.UserId, e.Date, e.Title, e.Description, e.Category, e.Status, e.Priority, e.DueDate, e.CreatedAt, e.UpdatedAt);
}

public sealed class IssueRequest : IValidatableObject
{
    [Required, NotAfterToday] public DateOnly? Date { get; init; }
    [Required, StringLength(150)] public string? Title { get; init; }
    [Required, StringLength(2000)] public string? Description { get; init; }
    [Required, EnumDataType(typeof(IssueSeverity))] public IssueSeverity? Severity { get; init; }
    [Required, EnumDataType(typeof(IssueStatus))] public IssueStatus? Status { get; init; }
    /// <summary>Optional for older clients: P3 on create, unchanged on update.</summary>
    [EnumDataType(typeof(IssuePriority))] public IssuePriority? Priority { get; init; }
    [StringLength(2000)] public string? ResolutionNotes { get; init; }

    public IEnumerable<ValidationResult> Validate(ValidationContext context)
    {
        if (Status is IssueStatus.Resolved or IssueStatus.Closed && string.IsNullOrWhiteSpace(ResolutionNotes))
            yield return new ValidationResult("Resolution notes are required when an issue is resolved or closed.", ["resolutionNotes"]);
    }
}

public sealed record IssueDto(int Id, int UserId, DateOnly Date, string Title, string Description,
    IssueSeverity Severity, IssueStatus Status, IssuePriority Priority, string? ResolutionNotes, DateTime CreatedAt, DateTime UpdatedAt)
{
    public static IssueDto From(Issue e) =>
        new(e.Id, e.UserId, e.Date, e.Title, e.Description, e.Severity, e.Status, e.Priority, e.ResolutionNotes, e.CreatedAt, e.UpdatedAt);
}

public sealed class FeedbackRequest
{
    [Required, NotAfterToday] public DateOnly? Date { get; init; }
    [Required, StringLength(150)] public string? Subject { get; init; }
    [Required, EnumDataType(typeof(FeedbackType))] public FeedbackType? Type { get; init; }
    [Required, StringLength(4000)] public string? Details { get; init; }
}

public sealed record FeedbackDto(int Id, int UserId, DateOnly Date, string Subject, FeedbackType Type, string Details,
    DateTime CreatedAt, DateTime UpdatedAt)
{
    public static FeedbackDto From(Feedback e) =>
        new(e.Id, e.UserId, e.Date, e.Subject, e.Type, e.Details, e.CreatedAt, e.UpdatedAt);
}

public sealed partial class NoteRequest : IValidatableObject
{
    public const int MaxTags = 10;

    [Required, NotAfterToday] public DateOnly? Date { get; init; }
    [Required, StringLength(150)] public string? Title { get; init; }
    [Required, StringLength(10000)] public string? Content { get; init; }
    public List<string>? Tags { get; init; }

    /// <summary>Trimmed, lower-cased, de-duplicated tags.</summary>
    public List<string> NormalizedTags() =>
        (Tags ?? []).Select(t => t.Trim().ToLowerInvariant()).Where(t => t.Length > 0).Distinct().ToList();

    public IEnumerable<ValidationResult> Validate(ValidationContext context)
    {
        var tags = NormalizedTags();
        if (tags.Count > MaxTags)
            yield return new ValidationResult($"A note can have at most {MaxTags} tags.", ["tags"]);
        if (tags.Any(t => !TagPattern().IsMatch(t)))
            yield return new ValidationResult("Tags must be 1-30 characters: letters, digits or hyphens.", ["tags"]);
    }

    [GeneratedRegex("^[a-z0-9-]{1,30}$")]
    private static partial Regex TagPattern();
}

public sealed record NoteDto(int Id, int UserId, DateOnly Date, string Title, string Content, IReadOnlyList<string> Tags,
    DateTime CreatedAt, DateTime UpdatedAt)
{
    public static NoteDto From(Note e) =>
        new(e.Id, e.UserId, e.Date, e.Title, e.Content, SplitTags(e.Tags), e.CreatedAt, e.UpdatedAt);

    public static IReadOnlyList<string> SplitTags(string tags) =>
        tags.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries);
}
