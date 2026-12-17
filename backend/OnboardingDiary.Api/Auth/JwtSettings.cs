namespace OnboardingDiary.Api.Auth;

public class JwtSettings
{
    public string Key { get; set; } = "";
    public string Issuer { get; set; } = "OnboardingDiary";
    public string Audience { get; set; } = "OnboardingDiary";
    public int ExpiryHours { get; set; } = 8;
}
