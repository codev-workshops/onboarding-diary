using System.ComponentModel.DataAnnotations;
using OnboardingDiary.Api.Entities;
using OnboardingDiary.Api.Validation;

namespace OnboardingDiary.Api.Dtos;

public sealed class RegisterRequest
{
    [Required, EmailAddress, StringLength(254)] public string? Email { get; init => field = value?.Trim(); }
    [Required, PasswordPolicy] public string? Password { get; init; }
    [Required, StringLength(100, MinimumLength = 2)] public string? FullName { get; init => field = value?.Trim(); }
    [Required, StringLength(100)] public string? Department { get; init => field = value?.Trim(); }
    [Required, WithinDaysOfToday(366)] public DateOnly? StartDate { get; init; }
}

public sealed class LoginRequest
{
    [Required, EmailAddress] public string? Email { get; init => field = value?.Trim(); }
    [Required] public string? Password { get; init; }
}

public sealed class UpdateProfileRequest
{
    [Required, StringLength(100, MinimumLength = 2)] public string? FullName { get; init => field = value?.Trim(); }
    [Required, StringLength(100)] public string? Department { get; init => field = value?.Trim(); }
    [Required, WithinDaysOfToday(366)] public DateOnly? StartDate { get; init; }
}

public sealed record AuthResponse(string Token, DateTime ExpiresAt, UserDto User);

public sealed record UserDto(
    int Id, string Email, string FullName, Role Role, string Department, DateOnly StartDate,
    int? ManagerId, string? ManagerName, bool IsActive)
{
    public static UserDto From(User u) =>
        new(u.Id, u.Email, u.FullName, u.Role, u.Department, u.StartDate, u.ManagerId, u.Manager?.FullName, u.IsActive);
}
