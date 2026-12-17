using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Identity;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using OnboardingDiary.Api.Data;
using OnboardingDiary.Api.Dtos;
using OnboardingDiary.Api.Entities;
using OnboardingDiary.Api.Errors;
using OnboardingDiary.Api.Services;

namespace OnboardingDiary.Api.Controllers;

[ApiController]
[Route("api/users")]
[Authorize(Roles = $"{nameof(Role.Manager)},{nameof(Role.Admin)}")]
public class UsersController(AppDbContext db, AccessService access, IPasswordHasher<User> hasher) : ControllerBase
{
    /// <summary>Admin: all users. Manager: only their assigned recruits.</summary>
    [HttpGet]
    public async Task<List<UserDto>> List(Role? role, string? search)
    {
        var query = access.VisibleRecruits().Include(u => u.Manager).AsQueryable();
        if (role is not null) query = query.Where(u => u.Role == role);
        if (!string.IsNullOrWhiteSpace(search))
        {
            var s = search.Trim().ToLower();
            query = query.Where(u => u.FullName.ToLower().Contains(s) || u.Email.Contains(s));
        }
        var users = await query.OrderBy(u => u.FullName).ToListAsync();
        return users.Select(UserDto.From).ToList();
    }

    [HttpGet("{id:int}")]
    public async Task<ActionResult<UserDto>> Get(int id) =>
        UserDto.From(await access.VisibleRecruits().Include(u => u.Manager).SingleOrDefaultAsync(u => u.Id == id)
                      ?? throw ApiProblemException.NotFound("User not found."));

    [HttpPost]
    [Authorize(Roles = nameof(Role.Admin))]
    public async Task<ActionResult<UserDto>> Create(CreateUserRequest req)
    {
        var email = req.Email!.Trim().ToLowerInvariant();
        if (await db.Users.AnyAsync(u => u.Email == email))
            return Problem(statusCode: StatusCodes.Status409Conflict, title: "Email is already registered.");

        var user = new User
        {
            Email = email,
            FullName = req.FullName!.Trim(),
            Department = req.Department!.Trim(),
            StartDate = req.StartDate!.Value,
            Role = req.Role!.Value,
            ManagerId = await ValidateManagerAsync(req.Role.Value, req.ManagerId, userId: null),
        };
        user.PasswordHash = hasher.HashPassword(user, req.Password!);
        db.Users.Add(user);
        await db.SaveChangesAsync();
        await db.Entry(user).Reference(u => u.Manager).LoadAsync();
        return CreatedAtAction(nameof(Get), new { id = user.Id }, UserDto.From(user));
    }

    [HttpPut("{id:int}")]
    [Authorize(Roles = nameof(Role.Admin))]
    public async Task<ActionResult<UserDto>> Update(int id, UpdateUserRequest req)
    {
        var user = await db.Users.SingleOrDefaultAsync(u => u.Id == id) ?? throw ApiProblemException.NotFound("User not found.");
        var newRole = req.Role!.Value;

        if (id == access.CurrentUserId && (newRole != Role.Admin || req.IsActive == false))
            throw ApiProblemException.Validation("role", "You cannot demote or deactivate your own account.");

        var managerId = await ValidateManagerAsync(newRole, req.ManagerId, id, user.ManagerId);

        if (user.Role == Role.Manager && newRole != Role.Manager)
            await db.Users.Where(u => u.ManagerId == id).ForEachAsync(u => u.ManagerId = null);

        user.FullName = req.FullName!.Trim();
        user.Department = req.Department!.Trim();
        user.StartDate = req.StartDate!.Value;
        user.Role = newRole;
        user.ManagerId = managerId;
        user.IsActive = req.IsActive!.Value;
        if (!string.IsNullOrEmpty(req.NewPassword))
            user.PasswordHash = hasher.HashPassword(user, req.NewPassword);

        await db.SaveChangesAsync();
        await db.Entry(user).Reference(u => u.Manager).LoadAsync();
        return UserDto.From(user);
    }

    private async Task<int?> ValidateManagerAsync(Role role, int? managerId, int? userId, int? currentManagerId = null)
    {
        if (managerId is null) return null;
        if (role != Role.Recruit)
            throw ApiProblemException.Validation("managerId", "Only recruits can be assigned a manager.");
        if (managerId == currentManagerId) return managerId;
        if (managerId == userId || !await db.Users.AnyAsync(u => u.Id == managerId && u.Role == Role.Manager && u.IsActive))
            throw ApiProblemException.Validation("managerId", "Manager must be an active user with the Manager role.");
        return managerId;
    }
}
