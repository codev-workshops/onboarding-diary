using System.ComponentModel.DataAnnotations;

namespace OnboardingDiary.Api.Validation;

/// <summary>Password policy: 8-100 characters with at least one letter and one digit.</summary>
public sealed class PasswordPolicyAttribute : ValidationAttribute
{
    public PasswordPolicyAttribute() : base("Password must be 8-100 characters and contain at least one letter and one digit.") { }

    public override bool IsValid(object? value) =>
        value is null || (value is string s && s.Length is >= 8 and <= 100 && s.Any(char.IsLetter) && s.Any(char.IsDigit));
}

/// <summary>Start date: from 1950-01-01 up to <see cref="DaysAhead"/> days after today (UTC). Null passes; combine with [Required].</summary>
public sealed class StartDateRangeAttribute(int daysAhead = 366) : ValidationAttribute
{
    private static readonly DateOnly Earliest = new(1950, 1, 1);
    public int DaysAhead { get; } = daysAhead;

    protected override ValidationResult? IsValid(object? value, ValidationContext context)
    {
        if (value is not DateOnly date) return ValidationResult.Success;
        return date >= Earliest && date <= DateOnly.FromDateTime(DateTime.UtcNow).AddDays(DaysAhead)
            ? ValidationResult.Success
            : new ValidationResult($"{context.DisplayName} must be after {Earliest:yyyy} and no more than {DaysAhead} days in the future.", [context.MemberName!]);
    }
}

/// <summary>Date may not be later than today (UTC) plus <see cref="DaysAhead"/> days. Null passes; combine with [Required].</summary>
public sealed class NotAfterTodayAttribute(int daysAhead = 0) : ValidationAttribute
{
    public int DaysAhead { get; } = daysAhead;

    protected override ValidationResult? IsValid(object? value, ValidationContext context)
    {
        if (value is not DateOnly date) return ValidationResult.Success;
        // +1 day: "today" for users ahead of UTC (e.g. IST after midnight) is still tomorrow in UTC.
        var limit = DateOnly.FromDateTime(DateTime.UtcNow).AddDays(DaysAhead + 1);
        if (date <= limit) return ValidationResult.Success;
        var message = DaysAhead == 0
            ? $"{context.DisplayName} cannot be in the future."
            : $"{context.DisplayName} cannot be more than {DaysAhead} days in the future.";
        return new ValidationResult(message, [context.MemberName!]);
    }
}
