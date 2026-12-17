using System.Security.Claims;
using OnboardingDiary.Api.Entities;

namespace OnboardingDiary.Api.Auth;

public static class ClaimNames
{
    public const string Name = "name";
    public const string Role = "role";
    public const string Sub = "sub";

    public static int GetUserId(this ClaimsPrincipal principal) =>
        int.Parse(principal.FindFirstValue(Sub) ?? throw new InvalidOperationException("Missing sub claim."));

    public static Role GetRole(this ClaimsPrincipal principal) =>
        Enum.Parse<Role>(principal.FindFirstValue(Role) ?? throw new InvalidOperationException("Missing role claim."));
}
