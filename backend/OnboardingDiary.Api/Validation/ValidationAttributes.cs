using System.ComponentModel.DataAnnotations;

namespace OnboardingDiary.Api.Validation;

/// <summary>Password policy: 8-100 characters with at least one letter and one digit.</summary>
public sealed class PasswordPolicyAttribute : ValidationAttribute
{
    public PasswordPolicyAttribute() : base("Password must be 8-100 characters and contain at least one letter and one digit.") { }

    public override bool IsValid(object? value) =>
        value is null || (value is string s && s.Length is >= 8 and <= 100 && s.Any(char.IsLetter) && s.Any(char.IsDigit));
}

/// <summary>Date must lie within ±<see cref="Days"/> days of today (UTC). Null passes; combine with [Required].</summary>
public sealed class WithinDaysOfTodayAttribute(int days) : ValidationAttribute
{
    public int Days { get; } = days;

    protected override ValidationResult? IsValid(object? value, ValidationContext context)
    {
        if (value is not DateOnly date) return ValidationResult.Success;
        var today = DateOnly.FromDateTime(DateTime.UtcNow);
        return date >= today.AddDays(-Days) && date <= today.AddDays(Days)
            ? ValidationResult.Success
            : new ValidationResult($"{context.DisplayName} must be within {Days} days of today.", [context.MemberName!]);
    }
}
