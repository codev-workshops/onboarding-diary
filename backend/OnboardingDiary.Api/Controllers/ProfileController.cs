using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using OnboardingDiary.Api.Auth;
using OnboardingDiary.Api.Data;
using OnboardingDiary.Api.Dtos;

namespace OnboardingDiary.Api.Controllers;

[ApiController]
[Route("api/profile")]
public class ProfileController(AppDbContext db) : ControllerBase
{
    [HttpGet]
    public async Task<ActionResult<UserDto>> Get()
    {
        var user = await db.Users.Include(u => u.Manager).SingleAsync(u => u.Id == User.GetUserId());
        return UserDto.From(user);
    }

    [HttpPut]
    public async Task<ActionResult<UserDto>> Update(UpdateProfileRequest req)
    {
        var user = await db.Users.Include(u => u.Manager).SingleAsync(u => u.Id == User.GetUserId());
        user.FullName = req.FullName!.Trim();
        user.Department = req.Department!.Trim();
        user.StartDate = req.StartDate!.Value;
        await db.SaveChangesAsync();
        return UserDto.From(user);
    }
}
