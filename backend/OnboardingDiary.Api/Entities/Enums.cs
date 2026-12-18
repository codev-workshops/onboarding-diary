namespace OnboardingDiary.Api.Entities;

public enum Role { Recruit, Manager, Admin }

public enum TaskCategory { Training, Setup, Meeting, Documentation, Development, Other }

public enum TaskStatus { NotStarted, InProgress, Completed, Blocked }

public enum Priority { Low, Medium, High }

public enum IssueSeverity { Low, Medium, High, Critical }

/// <summary>Issue priority: P1 is the most urgent.</summary>
public enum IssuePriority { P1 = 1, P2 = 2, P3 = 3, P4 = 4 }

/// <summary>Due-date filter for tasks; overdue means past due and not completed.</summary>
public enum TaskDue { Overdue, Today, Next7Days, NoDueDate }

public enum IssueStatus { Open, InProgress, Resolved, Closed }

public enum FeedbackType { Positive, Suggestion, Concern }
