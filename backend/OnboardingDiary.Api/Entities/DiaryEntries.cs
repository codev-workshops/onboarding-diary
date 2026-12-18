namespace OnboardingDiary.Api.Entities;

public abstract class DiaryEntry
{
    public int Id { get; set; }
    public int UserId { get; set; }
    public User? User { get; set; }
    public DateOnly Date { get; set; }
    public DateTime CreatedAt { get; set; } = DateTime.UtcNow;
    public DateTime UpdatedAt { get; set; } = DateTime.UtcNow;
}

public class TaskEntry : DiaryEntry
{
    public string Title { get; set; } = "";
    public string? Description { get; set; }
    public TaskCategory Category { get; set; }
    public TaskStatus Status { get; set; }
    public Priority Priority { get; set; }
    public DateOnly? DueDate { get; set; }
}

public class Issue : DiaryEntry
{
    public string Title { get; set; } = "";
    public string Description { get; set; } = "";
    public IssueSeverity Severity { get; set; }
    public IssueStatus Status { get; set; }
    public IssuePriority Priority { get; set; } = IssuePriority.P3;
    public string? ResolutionNotes { get; set; }
}

public class Feedback : DiaryEntry
{
    public string Subject { get; set; } = "";
    public FeedbackType Type { get; set; }
    public string Details { get; set; } = "";
}

public class Note : DiaryEntry
{
    public string Title { get; set; } = "";
    public string Content { get; set; } = "";
    /// <summary>Normalized, comma-separated, lower-case tags.</summary>
    public string Tags { get; set; } = "";
}
