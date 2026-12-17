using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using OnboardingDiary.Tests.Infrastructure;

namespace OnboardingDiary.Tests;

public class AuthTests
{
    private static object ValidRegistration(string email) => new
    {
        email, password = "Secret123", fullName = "Jane Doe", department = "Engineering",
        startDate = DateOnly.FromDateTime(DateTime.UtcNow).ToString("yyyy-MM-dd"),
    };

    [Fact]
    public async Task First_signup_becomes_admin_and_later_signups_are_recruits()
    {
        using var factory = new ApiFactory();
        var (_, first) = await factory.RegisterAsync("first@acme.com");
        var (_, second) = await factory.RegisterAsync("second@acme.com");

        Assert.Equal("Admin", first.User.Role);
        Assert.Equal("Recruit", second.User.Role);
    }

    [Fact]
    public async Task Register_ignores_role_in_payload()
    {
        using var factory = new ApiFactory();
        await factory.RegisterAsync("admin@acme.com");
        var client = factory.CreateClient();

        var res = await client.PostAsJsonAsync("/api/auth/register", new
        {
            email = "sneaky@acme.com", password = "Secret123", fullName = "Sneaky", department = "X",
            startDate = DateOnly.FromDateTime(DateTime.UtcNow).ToString("yyyy-MM-dd"), role = "Admin",
        });

        var auth = await res.Content.ReadFromJsonAsync<AuthResult>(ApiFactory.Json);
        Assert.Equal("Recruit", auth!.User.Role);
    }

    [Fact]
    public async Task Duplicate_email_is_rejected_case_insensitively()
    {
        using var factory = new ApiFactory();
        await factory.RegisterAsync("jane@acme.com");

        var res = await factory.CreateClient().PostAsJsonAsync("/api/auth/register", ValidRegistration("JANE@acme.com"));

        Assert.Equal(HttpStatusCode.Conflict, res.StatusCode);
    }

    [Theory]
    [InlineData("not-an-email", "Secret123", "email")]
    [InlineData("a@acme.com", "short1", "password")]
    [InlineData("a@acme.com", "lettersonly", "password")]
    public async Task Invalid_registration_returns_field_errors(string email, string password, string field)
    {
        using var factory = new ApiFactory();
        var res = await factory.CreateClient().PostAsJsonAsync("/api/auth/register", new
        {
            email, password, fullName = "Jane Doe", department = "Eng",
            startDate = DateOnly.FromDateTime(DateTime.UtcNow).ToString("yyyy-MM-dd"),
        });

        Assert.Equal(HttpStatusCode.BadRequest, res.StatusCode);
        var body = await res.Content.ReadAsStringAsync();
        Assert.Contains($"\"{char.ToUpperInvariant(field[0])}{field[1..]}\"", body, StringComparison.OrdinalIgnoreCase);
    }

    [Fact]
    public async Task Login_succeeds_with_valid_credentials_and_fails_generically_otherwise()
    {
        using var factory = new ApiFactory();
        await factory.RegisterAsync("jane@acme.com");
        var client = factory.CreateClient();

        var ok = await client.PostAsJsonAsync("/api/auth/login", new { email = "Jane@Acme.com", password = "Secret123" });
        var badPassword = await client.PostAsJsonAsync("/api/auth/login", new { email = "jane@acme.com", password = "Wrong1234" });
        var unknown = await client.PostAsJsonAsync("/api/auth/login", new { email = "nobody@acme.com", password = "Secret123" });

        Assert.Equal(HttpStatusCode.OK, ok.StatusCode);
        Assert.Equal(HttpStatusCode.Unauthorized, badPassword.StatusCode);
        Assert.Equal(HttpStatusCode.Unauthorized, unknown.StatusCode);
        Assert.Contains("Invalid email or password", await badPassword.Content.ReadAsStringAsync());
    }

    [Fact]
    public async Task Protected_endpoints_require_a_valid_token()
    {
        using var factory = new ApiFactory();
        var client = factory.CreateClient();

        Assert.Equal(HttpStatusCode.Unauthorized, (await client.GetAsync("/api/profile")).StatusCode);

        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", "garbage");
        Assert.Equal(HttpStatusCode.Unauthorized, (await client.GetAsync("/api/profile")).StatusCode);
        Assert.Equal(HttpStatusCode.OK, (await factory.CreateClient().GetAsync("/api/health")).StatusCode);
    }

    [Fact]
    public async Task Profile_can_be_read_and_updated()
    {
        using var factory = new ApiFactory();
        var (client, _) = await factory.RegisterAsync("jane@acme.com");

        var res = await client.PutAsJsonAsync("/api/profile", new { fullName = "Jane Smith", department = "QA", startDate = "2026-12-01" });
        res.EnsureSuccessStatusCode();
        var profile = await client.GetFromJsonAsync<UserResult>("/api/profile", ApiFactory.Json);

        Assert.Equal("Jane Smith", profile!.FullName);
        Assert.Equal("QA", profile.Department);
        Assert.Equal("jane@acme.com", profile.Email);
    }

    [Fact]
    public async Task Login_is_rate_limited()
    {
        using var factory = new ApiFactory(authPerMinute: 2);
        var client = factory.CreateClient();
        var login = new { email = "x@acme.com", password = "Secret123" };

        await client.PostAsJsonAsync("/api/auth/login", login);
        await client.PostAsJsonAsync("/api/auth/login", login);
        var third = await client.PostAsJsonAsync("/api/auth/login", login);

        Assert.Equal(HttpStatusCode.TooManyRequests, third.StatusCode);
    }
}
