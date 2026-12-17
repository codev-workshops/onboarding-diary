using System.Net;
using System.Net.Http.Json;
using System.Text.Json;
using OnboardingDiary.Tests.Infrastructure;

namespace OnboardingDiary.Tests;

public class UsersTests
{
    private static async Task<JsonElement> Json(HttpResponseMessage res) => await res.Content.ReadFromJsonAsync<JsonElement>();

    [Fact]
    public async Task Manager_sees_only_assigned_recruits_and_recruits_are_forbidden()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);

        var list = await Json(await s.Manager.GetAsync("/api/users"));
        Assert.Equal(s.RecruitAId, Assert.Single(list.EnumerateArray()).GetProperty("id").GetInt32());
        Assert.Equal(HttpStatusCode.NotFound, (await s.Manager.GetAsync($"/api/users/{s.RecruitBId}")).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await s.Manager.PostAsJsonAsync("/api/users", new { })).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await s.RecruitA.GetAsync("/api/users")).StatusCode);

        var all = await Json(await s.Admin.GetAsync("/api/users"));
        Assert.Equal(4, all.GetArrayLength());
        var search = await Json(await s.Admin.GetAsync("/api/users?role=Recruit&search=amy"));
        var amy = Assert.Single(search.EnumerateArray());
        Assert.Equal("Max Manager", amy.GetProperty("managerName").GetString());
    }

    [Fact]
    public async Task Admin_creates_users_and_rejects_duplicates()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        object Body(string email) => new
        {
            email, password = "Secret123", fullName = "New Recruit", department = "Ops",
            startDate = Scenario.Today, role = "Recruit", managerId = s.ManagerId,
        };

        var created = await s.Admin.PostAsJsonAsync("/api/users", Body("new@acme.com"));
        Assert.Equal(HttpStatusCode.Created, created.StatusCode);
        Assert.Equal(s.ManagerId, (await Json(created)).GetProperty("managerId").GetInt32());
        Assert.Equal(HttpStatusCode.Conflict, (await s.Admin.PostAsJsonAsync("/api/users", Body("NEW@acme.com"))).StatusCode);
        await f.LoginAsync("new@acme.com");
    }

    [Fact]
    public async Task Admin_cannot_demote_or_deactivate_self()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        Assert.Equal(HttpStatusCode.BadRequest, (await s.Admin.PutAsJsonAsync($"/api/users/{s.AdminId}", Scenario.UpdateBody("Ada", "Recruit", null))).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await s.Admin.PutAsJsonAsync($"/api/users/{s.AdminId}", Scenario.UpdateBody("Ada", "Admin", null, isActive: false))).StatusCode);
    }

    [Fact]
    public async Task Manager_assignment_must_target_an_active_manager()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        var res = await s.Admin.PutAsJsonAsync($"/api/users/{s.RecruitBId}", Scenario.UpdateBody("Bob", "Recruit", s.RecruitAId));
        Assert.Equal(HttpStatusCode.BadRequest, res.StatusCode);
        Assert.True((await Json(res)).GetProperty("errors").TryGetProperty("managerId", out _));
    }

    [Fact]
    public async Task Deactivation_blocks_login_and_existing_tokens()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        (await s.Admin.PutAsJsonAsync($"/api/users/{s.RecruitBId}", Scenario.UpdateBody("Bob", "Recruit", null, isActive: false))).EnsureSuccessStatusCode();

        Assert.Equal(HttpStatusCode.Unauthorized, (await s.RecruitB.GetAsync("/api/profile")).StatusCode);
        var login = await f.CreateClient().PostAsJsonAsync("/api/auth/login", new { email = "bob@acme.com", password = "Secret123" });
        Assert.Equal(HttpStatusCode.Forbidden, login.StatusCode);
    }

    [Fact]
    public async Task Demoting_a_manager_invalidates_their_token_and_unassigns_recruits()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        (await s.Admin.PutAsJsonAsync($"/api/users/{s.ManagerId}", Scenario.UpdateBody("Max", "Recruit", null))).EnsureSuccessStatusCode();

        Assert.Equal(HttpStatusCode.Unauthorized, (await s.Manager.GetAsync("/api/users")).StatusCode);
        var amy = await Json(await s.Admin.GetAsync($"/api/users/{s.RecruitAId}"));
        Assert.Equal(JsonValueKind.Null, amy.GetProperty("managerId").ValueKind);
    }
}
