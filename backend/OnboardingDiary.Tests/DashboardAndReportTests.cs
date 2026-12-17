using System.Net;
using System.Net.Http.Json;
using System.Text;
using System.Text.Json;
using OnboardingDiary.Tests.Infrastructure;

namespace OnboardingDiary.Tests;

public class DashboardAndReportTests
{
    private static async Task<JsonElement> Json(HttpResponseMessage res) => await res.Content.ReadFromJsonAsync<JsonElement>();

    private static async Task SeedAsync(Scenario s)
    {
        await s.RecruitA.PostAsJsonAsync("/api/tasks", Scenario.Task("Setup laptop", status: "Completed"));
        await s.RecruitA.PostAsJsonAsync("/api/tasks", Scenario.Task("=HYPERLINK(\"x\")", status: "InProgress"));
        await s.RecruitA.PostAsJsonAsync("/api/tasks", Scenario.Task("Read, \"handbook\"", status: "Completed"));
        await s.RecruitA.PostAsJsonAsync("/api/issues", new { date = Scenario.Today, title = "VPN down", description = "d", severity = "High", status = "Open" });
        await s.RecruitA.PostAsJsonAsync("/api/feedback", new { date = Scenario.Today, subject = "Great buddy", type = "Positive", details = "Helpful" });
        await s.RecruitA.PostAsJsonAsync("/api/notes", new { date = Scenario.Today, title = "Secret note", content = "c" });
    }

    [Fact]
    public async Task Dashboard_summarises_the_recruit()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        await SeedAsync(s);

        var d = await Json(await s.RecruitA.GetAsync("/api/dashboard"));
        Assert.Equal(3, d.GetProperty("tasks").GetProperty("total").GetInt32());
        Assert.Equal(67, d.GetProperty("taskCompletionPercent").GetInt32());
        Assert.Equal(1, d.GetProperty("issues").GetProperty("open").GetInt32());
        Assert.Equal("VPN down", Assert.Single(d.GetProperty("openIssues").EnumerateArray()).GetProperty("title").GetString());
        Assert.Equal(1, d.GetProperty("notesCount").GetInt32());
        Assert.Equal(6, d.GetProperty("recentEntries").GetArrayLength());

        Assert.Equal(HttpStatusCode.OK, (await s.Manager.GetAsync($"/api/dashboard?recruitId={s.RecruitAId}")).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await s.Manager.GetAsync("/api/dashboard")).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await s.Manager.GetAsync($"/api/dashboard?recruitId={s.RecruitBId}")).StatusCode);
    }

    [Fact]
    public async Task Csv_report_escapes_values_and_guards_formulas()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        await SeedAsync(s);

        var res = await s.Manager.GetAsync($"/api/reports?recruitId={s.RecruitAId}&type=Tasks&format=Csv&from={Scenario.Today}&to={Scenario.Today}");
        Assert.Equal(HttpStatusCode.OK, res.StatusCode);
        Assert.Equal("text/csv", res.Content.Headers.ContentType!.MediaType);
        Assert.StartsWith("onboarding-tasks-amy-recruit-", res.Content.Headers.ContentDisposition!.FileNameStar ?? res.Content.Headers.ContentDisposition.FileName);

        var bytes = await res.Content.ReadAsByteArrayAsync();
        Assert.Equal(Encoding.UTF8.GetPreamble(), bytes[..3]);
        var lines = Encoding.UTF8.GetString(bytes[3..]).Split("\r\n", StringSplitOptions.RemoveEmptyEntries);
        Assert.Equal("Date,Title,Description,Category,Status,Priority", lines[0]);
        Assert.Equal(4, lines.Length);
        Assert.Contains(lines, l => l.Contains("\"'=HYPERLINK(\"\"x\"\")\""));
        Assert.Contains(lines, l => l.Contains("\"Read, \"\"handbook\"\"\""));
    }

    [Fact]
    public async Task Combined_csv_contains_tasks_issues_feedback_but_not_notes()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        await SeedAsync(s);

        var csv = await s.RecruitA.GetStringAsync($"/api/reports?type=Combined&format=Csv&from={Scenario.Today}&to={Scenario.Today}");
        Assert.Contains("EntryType,Date,Title,Details,Category/Type,Status,Priority/Severity,ResolutionNotes", csv);
        Assert.Contains("Issue,", csv);
        Assert.Contains("Feedback,", csv);
        Assert.DoesNotContain("Secret note", csv);
    }

    [Fact]
    public async Task Pdf_report_is_generated()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        await SeedAsync(s);

        var res = await s.Admin.GetAsync($"/api/reports?recruitId={s.RecruitAId}&type=Combined&format=Pdf&from={Scenario.Today}&to={Scenario.Today}");
        Assert.Equal(HttpStatusCode.OK, res.StatusCode);
        Assert.Equal("application/pdf", res.Content.Headers.ContentType!.MediaType);
        var bytes = await res.Content.ReadAsByteArrayAsync();
        Assert.Equal("%PDF", Encoding.ASCII.GetString(bytes[..4]));
    }

    [Theory]
    [InlineData("type=Tasks&format=Csv&from=2026-02-01&to=2026-01-01")]
    [InlineData("type=Tasks&format=Csv&from=2024-01-01&to=2026-01-01")]
    [InlineData("type=Nope&format=Csv&from=2026-01-01&to=2026-01-02")]
    [InlineData("type=Tasks&format=Csv")]
    public async Task Report_rejects_invalid_queries(string query)
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        Assert.Equal(HttpStatusCode.BadRequest, (await s.RecruitA.GetAsync($"/api/reports?{query}")).StatusCode);
    }

    [Fact]
    public async Task Manager_cannot_report_on_unassigned_recruit()
    {
        using var f = new ApiFactory();
        var s = await Scenario.CreateAsync(f);
        var res = await s.Manager.GetAsync($"/api/reports?recruitId={s.RecruitBId}&type=Tasks&format=Pdf&from=2026-01-01&to=2026-01-02");
        Assert.Equal(HttpStatusCode.NotFound, res.StatusCode);
    }
}
