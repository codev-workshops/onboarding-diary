namespace OnboardingDiary.Api.Entities;

public enum Role { Recruit, Manager, Admin }

public enum TaskCategory { Training, Setup, Meeting, Documentation, Development, Other }

public enum TaskStatus { NotStarted, InProgress, Completed, Blocked }

public enum Priority { Low, Medium, High }

public enum IssueSeverity { Low, Medium, High, Critical }

public enum IssueStatus { Open, InProgress, Resolved, Closed }

public enum FeedbackType { Positive, Suggestion, Concern }
