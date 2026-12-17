using System.Text;
using Microsoft.Extensions.Options;
using Microsoft.IdentityModel.JsonWebTokens;
using Microsoft.IdentityModel.Tokens;
using OnboardingDiary.Api.Dtos;
using OnboardingDiary.Api.Entities;

namespace OnboardingDiary.Api.Auth;

public class TokenService(IOptions<JwtSettings> options, TimeProvider clock)
{
    private readonly JwtSettings _settings = options.Value;

    public AuthResponse CreateAuthResponse(User user)
    {
        var expires = clock.GetUtcNow().UtcDateTime.AddHours(_settings.ExpiryHours);
        var descriptor = new SecurityTokenDescriptor
        {
            Issuer = _settings.Issuer,
            Audience = _settings.Audience,
            Expires = expires,
            SigningCredentials = new SigningCredentials(SigningKey(_settings), SecurityAlgorithms.HmacSha256),
            Claims = new Dictionary<string, object>
            {
                [JwtRegisteredClaimNames.Sub] = user.Id.ToString(),
                [JwtRegisteredClaimNames.Email] = user.Email,
                [ClaimNames.Name] = user.FullName,
                [ClaimNames.Role] = user.Role.ToString(),
            },
        };
        return new AuthResponse(new JsonWebTokenHandler().CreateToken(descriptor), expires, UserDto.From(user));
    }

    public static SymmetricSecurityKey SigningKey(JwtSettings settings) => new(Encoding.UTF8.GetBytes(settings.Key));
}
