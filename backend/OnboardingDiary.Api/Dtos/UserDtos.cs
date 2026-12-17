using System.ComponentModel.DataAnnotations;
using OnboardingDiary.Api.Entities;
using OnboardingDiary.Api.Validation;

namespace OnboardingDiary.Api.Dtos;

public sealed class CreateUserRequest
{
    [Required, EmailAddress, StringLength(254)] public string? Email { get; init => field = value?.Trim(); }
    [Required, PasswordPolicy] public string? Password { get; init; }
    [Required, StringLength(100, MinimumLength = 2)] public string? FullName { get; init => field = value?.Trim(); }
    [Required, StringLength(100)] public string? Department { get; init => field = value?.Trim(); }
    [Required, StartDateRange] public DateOnly? StartDate { get; init; }
    [Required] public Role? Role { get; init; }
    public int? ManagerId { get; init; }
}

public sealed class UpdateUserRequest
{
    [Required, StringLength(100, MinimumLength = 2)] public string? FullName { get; init => field = value?.Trim(); }
    [Required, StringLength(100)] public string? Department { get; init => field = value?.Trim(); }
    [Required, StartDateRange] public DateOnly? StartDate { get; init; }
    [Required] public Role? Role { get; init; }
    public int? ManagerId { get; init; }
    [Required] public bool? IsActive { get; init; }
    /// <summary>Optional admin password reset.</summary>
    [PasswordPolicy] public string? NewPassword { get; init; }
}
