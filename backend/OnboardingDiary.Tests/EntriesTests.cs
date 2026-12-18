using System.Net;
using System.Net.Http.Json;
using System.Text.Json;
using OnboardingDiary.Tests.Infrastructure;

namespace OnboardingDiary.Tests;

public class EntriesTests
{
    private static async Task<JsonElement> Json(HttpResponseMessage res) => await res.Content.ReadFromJsonAsync<JsonElement>();

    [Fact]
    public async Task Recruit_can_create_read_update_and_delete_a_task()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);

        var created = await s.RecruitA.PostAsJsonAsync("/api/tasks", Scenario.Task());
        Assert.Equal(HttpStatusCode.Created, created.StatusCode);
        Assert.NotNull(created.Headers.Location);
        var id = (await Json(created)).GetProperty("id").GetInt32();

        var updated = await s.RecruitA.PutAsJsonAsync($"/api/tasks/{id}", Scenario.Task(title: "  Laptop setup v2 ", status: "InProgress"));
        Assert.Equal(HttpStatusCode.OK, updated.StatusCode);
        var body = await Json(updated);
        Assert.Equal("Laptop setup v2", body.GetProperty("title").GetString());
        Assert.Equal("InProgress", body.GetProperty("status").GetString());

        Assert.Equal(HttpStatusCode.NoContent, (await s.RecruitA.DeleteAsync($"/api/tasks/{id}")).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await s.RecruitA.GetAsync($"/api/tasks/{id}")).StatusCode);
    }

    [Fact]
    public async Task Lists_apply_filters()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        var yesterday = DateOnly.FromDateTime(DateTime.UtcNow).AddDays(-1).ToString("yyyy-MM-dd");
        await s.RecruitA.PostAsJsonAsync("/api/tasks", Scenario.Task("A", "Setup", "Completed", yesterday));
        await s.RecruitA.PostAsJsonAsync("/api/tasks", Scenario.Task("B", "Training", "Completed"));
        await s.RecruitA.PostAsJsonAsync("/api/tasks", Scenario.Task("C", "Training", "Blocked"));
        await s.RecruitA.PostAsJsonAsync("/api/notes", new { date = Scenario.Today, title = "N1", content = "c", tags = new[] { " Git ", "git", "Week-1" } });
        await s.RecruitA.PostAsJsonAsync("/api/notes", new { date = Scenario.Today, title = "N2", content = "c", tags = new[] { "github" } });

        var training = await Json(await s.RecruitA.GetAsync("/api/tasks?category=Training&status=Completed"));
        Assert.Equal("B", Assert.Single(training.EnumerateArray()).GetProperty("title").GetString());

        var ranged = await Json(await s.RecruitA.GetAsync($"/api/tasks?from={yesterday}&to={yesterday}"));
        Assert.Equal("A", Assert.Single(ranged.EnumerateArray()).GetProperty("title").GetString());

        var tagged = await Json(await s.RecruitA.GetAsync("/api/notes?tag=GIT"));
        var note = Assert.Single(tagged.EnumerateArray());
        Assert.Equal(["git", "week-1"], note.GetProperty("tags").EnumerateArray().Select(t => t.GetString()));
    }

    [Fact]
    public async Task Tasks_store_due_dates_and_filter_by_due()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        var today = DateOnly.FromDateTime(DateTime.UtcNow);
        string D(int days) => today.AddDays(days).ToString("yyyy-MM-dd");
        object T(string title, string status, string date, string? dueDate) =>
            new { date, title, category = "Setup", status, priority = "Medium", dueDate };

        var late = await s.RecruitA.PostAsJsonAsync("/api/tasks", T("Late", "InProgress", D(-5), D(-1)));
        Assert.Equal(D(-1), (await Json(late)).GetProperty("dueDate").GetString());
        await s.RecruitA.PostAsJsonAsync("/api/tasks", T("Done late", "Completed", D(-5), D(-1)));
        await s.RecruitA.PostAsJsonAsync("/api/tasks", T("Due today", "NotStarted", D(-1), D(0)));
        await s.RecruitA.PostAsJsonAsync("/api/tasks", T("Next week", "NotStarted", D(0), D(6)));
        await s.RecruitA.PostAsJsonAsync("/api/tasks", T("Someday", "NotStarted", D(0), null));

        async Task<string[]> Titles(string q) =>
            (await Json(await s.RecruitA.GetAsync($"/api/tasks?{q}"))).EnumerateArray().Select(e => e.GetProperty("title").GetString()!).Order().ToArray();
        Assert.Equal(["Late"], await Titles($"due=Overdue&today={D(0)}"));
        Assert.Equal(["Due today"], await Titles($"due=Today&today={D(0)}"));
        Assert.Equal(["Due today", "Next week"], await Titles($"due=Next7Days&today={D(0)}"));
        Assert.Equal(["Someday"], await Titles("due=NoDueDate"));
        // The client's local date decides what counts as overdue.
        Assert.Equal(["Due today", "Late"], await Titles($"due=Overdue&today={D(1)}"));
        Assert.Equal(5, (await Titles("")).Length);

        var bad = await s.RecruitA.PostAsJsonAsync("/api/tasks", T("Bad", "NotStarted", D(0), D(-1)));
        Assert.Equal(HttpStatusCode.BadRequest, bad.StatusCode);
        Assert.True((await Json(bad)).GetProperty("errors").TryGetProperty("dueDate", out _));
    }

    [Fact]
    public async Task Issues_store_priority_and_filter_by_it()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        object I(string title, string? priority) =>
            new { date = Scenario.Today, title, description = "d", severity = "Low", status = "Open", priority };

        var p1 = await Json(await s.RecruitA.PostAsJsonAsync("/api/issues", I("Urgent", "P1")));
        Assert.Equal("P1", p1.GetProperty("priority").GetString());
        var legacy = await Json(await s.RecruitA.PostAsJsonAsync("/api/issues", I("No priority sent", null)));
        Assert.Equal("P3", legacy.GetProperty("priority").GetString());

        // Omitting priority on update keeps the stored value.
        var id = p1.GetProperty("id").GetInt32();
        var updated = await Json(await s.RecruitA.PutAsJsonAsync($"/api/issues/{id}", I("Urgent v2", null)));
        Assert.Equal("P1", updated.GetProperty("priority").GetString());

        var filtered = await Json(await s.RecruitA.GetAsync("/api/issues?priority=P1"));
        Assert.Equal("Urgent v2", Assert.Single(filtered.EnumerateArray()).GetProperty("title").GetString());

        // "P1, P4" parses as flags (value 5); it must be rejected, not saved.
        foreach (var bad in new[] { "P5", "P1, P4" })
            Assert.Equal(HttpStatusCode.BadRequest, (await s.RecruitA.PostAsJsonAsync("/api/issues", I("Bad", bad))).StatusCode);
        Assert.Equal(2, (await Json(await s.RecruitA.GetAsync("/api/issues"))).GetArrayLength());
    }

    [Fact]
    public async Task Recruit_cannot_see_or_change_another_recruits_entries()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        var id = (await Json(await s.RecruitA.PostAsJsonAsync("/api/tasks", Scenario.Task()))).GetProperty("id").GetInt32();

        Assert.Equal(HttpStatusCode.NotFound, (await s.RecruitB.GetAsync($"/api/tasks/{id}")).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await s.RecruitB.PutAsJsonAsync($"/api/tasks/{id}", Scenario.Task())).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await s.RecruitB.DeleteAsync($"/api/tasks/{id}")).StatusCode);
        // recruitId is ignored for Recruits: they always get their own data.
        Assert.Empty((await Json(await s.RecruitB.GetAsync($"/api/tasks?recruitId={s.RecruitAId}"))).EnumerateArray());
    }

    [Fact]
    public async Task Manager_reads_assigned_recruit_entries_and_notes_but_cannot_write()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        var taskId = (await Json(await s.RecruitA.PostAsJsonAsync("/api/tasks", Scenario.Task()))).GetProperty("id").GetInt32();
        var noteId = (await Json(await s.RecruitA.PostAsJsonAsync("/api/notes", new { date = Scenario.Today, title = "Private", content = "c" }))).GetProperty("id").GetInt32();
        await s.RecruitB.PostAsJsonAsync("/api/notes", new { date = Scenario.Today, title = "Bob's", content = "c" });

        Assert.Single((await Json(await s.Manager.GetAsync($"/api/notes?recruitId={s.RecruitAId}"))).EnumerateArray());
        Assert.Equal(HttpStatusCode.OK, (await s.Manager.GetAsync($"/api/notes/{noteId}")).StatusCode);
        Assert.Equal(HttpStatusCode.OK, (await s.Manager.GetAsync($"/api/tasks/{taskId}")).StatusCode);

        Assert.Equal(HttpStatusCode.NotFound, (await s.Manager.GetAsync($"/api/notes?recruitId={s.RecruitBId}")).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await s.Manager.GetAsync("/api/tasks")).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await s.Manager.PostAsJsonAsync("/api/tasks", Scenario.Task())).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await s.Manager.PutAsJsonAsync($"/api/tasks/{taskId}", Scenario.Task())).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await s.Manager.DeleteAsync($"/api/notes/{noteId}")).StatusCode);
    }

    [Fact]
    public async Task Admin_reads_any_recruit_including_notes()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        await s.RecruitB.PostAsJsonAsync("/api/notes", new { date = Scenario.Today, title = "Bob's", content = "c" });

        Assert.Single((await Json(await s.Admin.GetAsync($"/api/notes?recruitId={s.RecruitBId}"))).EnumerateArray());
        Assert.Equal(HttpStatusCode.Forbidden, (await s.Admin.PostAsJsonAsync("/api/notes", new { date = Scenario.Today, title = "x", content = "c" })).StatusCode);
    }

    [Theory]
    [InlineData("/api/tasks", """{"date":"TODAY","title":"","category":"Setup","status":"Completed","priority":"High"}""", "title")]
    [InlineData("/api/tasks", """{"date":"TODAY","title":"x","category":"Nope","status":"Completed","priority":"High"}""", null)]
    [InlineData("/api/tasks", """{"date":"FUTURE","title":"x","category":"Setup","status":"Completed","priority":"High"}""", "date")]
    [InlineData("/api/issues", """{"date":"TOMORROW","title":"x","description":"d","severity":"Low","status":"Open"}""", "date")]
    [InlineData("/api/issues", """{"date":"TODAY","title":"x","description":"d","severity":"Low","status":"Resolved"}""", "resolutionNotes")]
    [InlineData("/api/feedback", """{"date":"TODAY","subject":"x","type":"Positive","details":""}""", "details")]
    [InlineData("/api/notes", """{"date":"TODAY","title":"x","content":"c","tags":["no spaces allowed"]}""", "tags")]
    public async Task Invalid_entries_return_validation_problem(string url, string json, string? field)
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        var today = DateOnly.FromDateTime(DateTime.UtcNow);
        json = json.Replace("TODAY", today.ToString("yyyy-MM-dd"))
            .Replace("TOMORROW", today.AddDays(2).ToString("yyyy-MM-dd"))
            .Replace("FUTURE", today.AddDays(32).ToString("yyyy-MM-dd"));

        var res = await s.RecruitA.PostAsync(url, new StringContent(json, System.Text.Encoding.UTF8, "application/json"));

        Assert.Equal(HttpStatusCode.BadRequest, res.StatusCode);
        if (field is not null)
            Assert.True((await Json(res)).GetProperty("errors").TryGetProperty(field, out _), $"expected error for {field}");
    }

    [Fact]
    public async Task List_rejects_inverted_date_range()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        var res = await s.RecruitA.GetAsync("/api/tasks?from=2026-02-01&to=2026-01-01");
        Assert.Equal(HttpStatusCode.BadRequest, res.StatusCode);
        Assert.True((await Json(res)).GetProperty("errors").TryGetProperty("from", out _));
    }
}
