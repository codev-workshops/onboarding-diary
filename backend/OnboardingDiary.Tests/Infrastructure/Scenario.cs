using System.Net.Http.Json;

namespace OnboardingDiary.Tests.Infrastructure;

/// <summary>Admin, a Manager with assigned Recruit A, and unassigned Recruit B.</summary>
public sealed record Scenario(HttpClient Admin, HttpClient Manager, HttpClient RecruitA, HttpClient RecruitB,
    int AdminId, int ManagerId, int RecruitAId, int RecruitBId)
{
    public static string Today => DateOnly.FromDateTime(DateTime.UtcNow).ToString("yyyy-MM-dd");

    public static async Task<Scenario> CreateAsync(ApiFactory factory)
    {
        var (admin, adminAuth) = await factory.RegisterAsync("admin@acme.com", fullName: "Ada Admin");
        var (_, managerAuth) = await factory.RegisterAsync("manager@acme.com", fullName: "Max Manager");
        var (recruitA, a) = await factory.RegisterAsync("amy@acme.com", fullName: "Amy Recruit");
        var (recruitB, b) = await factory.RegisterAsync("bob@acme.com", fullName: "Bob Recruit");

        (await admin.PutAsJsonAsync($"/api/users/{managerAuth.User.Id}", UpdateBody("Max Manager", "Manager", null))).EnsureSuccessStatusCode();
        (await admin.PutAsJsonAsync($"/api/users/{a.User.Id}", UpdateBody("Amy Recruit", "Recruit", managerAuth.User.Id))).EnsureSuccessStatusCode();
        var manager = await factory.LoginAsync("manager@acme.com");

        return new Scenario(admin, manager, recruitA, recruitB, adminAuth.User.Id, managerAuth.User.Id, a.User.Id, b.User.Id);
    }

    public static object UpdateBody(string fullName, string role, int? managerId, bool isActive = true) =>
        new { fullName, department = "Engineering", startDate = Today, role, managerId, isActive };

    public static object Task(string title = "Laptop setup", string category = "Setup", string status = "Completed", string? date = null) =>
        new { date = date ?? Today, title, description = "Install tools", category, status, priority = "High" };
}
