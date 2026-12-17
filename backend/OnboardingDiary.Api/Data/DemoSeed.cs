using Microsoft.AspNetCore.Identity;
using OnboardingDiary.Api.Entities;
using TaskStatus = OnboardingDiary.Api.Entities.TaskStatus;

namespace OnboardingDiary.Api.Data;

/// <summary>Optional demo data (Seed:Demo=true, Development only). Runs only on an empty database.</summary>
public static class DemoSeed
{
    public const string DemoPassword = "Passw0rd!";

    public static void Run(AppDbContext db, IPasswordHasher<User> hasher)
    {
        if (db.Users.Any()) return;

        var today = DateOnly.FromDateTime(DateTime.UtcNow);
        User NewUser(string email, string name, Role role, string dept, User? manager = null)
        {
            var u = new User { Email = email, FullName = name, Role = role, Department = dept, StartDate = today.AddDays(-14), Manager = manager };
            u.PasswordHash = hasher.HashPassword(u, DemoPassword);
            return u;
        }

        var admin = NewUser("admin@demo.local", "Alex Admin", Role.Admin, "People Ops");
        var manager = NewUser("manager@demo.local", "Morgan Manager", Role.Manager, "Engineering");
        var recruit = NewUser("recruit@demo.local", "Riley Recruit", Role.Recruit, "Engineering", manager);
        db.Users.AddRange(admin, manager, recruit);

        db.Tasks.AddRange(
            new TaskEntry { User = recruit, Date = today.AddDays(-10), Title = "Set up laptop", Description = "Install IDE, VPN and SDKs", Category = TaskCategory.Setup, Status = TaskStatus.Completed, Priority = Priority.High },
            new TaskEntry { User = recruit, Date = today.AddDays(-8), Title = "Security training", Category = TaskCategory.Training, Status = TaskStatus.Completed, Priority = Priority.Medium },
            new TaskEntry { User = recruit, Date = today.AddDays(-5), Title = "Read architecture docs", Category = TaskCategory.Documentation, Status = TaskStatus.InProgress, Priority = Priority.Medium },
            new TaskEntry { User = recruit, Date = today.AddDays(-2), Title = "First bug fix", Category = TaskCategory.Development, Status = TaskStatus.NotStarted, Priority = Priority.High });
        db.Issues.AddRange(
            new Issue { User = recruit, Date = today.AddDays(-9), Title = "No VPN access", Description = "VPN profile missing", Severity = IssueSeverity.High, Status = IssueStatus.Resolved, ResolutionNotes = "IT issued a new profile" },
            new Issue { User = recruit, Date = today.AddDays(-3), Title = "Build fails locally", Description = "Missing env variables", Severity = IssueSeverity.Medium, Status = IssueStatus.Open });
        db.Feedback.AddRange(
            new Feedback { User = recruit, Date = today.AddDays(-7), Subject = "Great buddy program", Type = FeedbackType.Positive, Details = "My buddy answered every question quickly." },
            new Feedback { User = recruit, Date = today.AddDays(-1), Subject = "Docs are scattered", Type = FeedbackType.Suggestion, Details = "A single onboarding wiki page would help." });
        db.Notes.Add(new Note { User = recruit, Date = today.AddDays(-4), Title = "Useful contacts", Content = "IT helpdesk: ext 1234", Tags = "contacts,it" });

        db.SaveChanges();
    }
}
