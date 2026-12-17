using System.Security.Claims;
using Microsoft.EntityFrameworkCore;
using OnboardingDiary.Api.Auth;
using OnboardingDiary.Api.Data;
using OnboardingDiary.Api.Entities;
using OnboardingDiary.Api.Errors;

namespace OnboardingDiary.Api.Services;

/// <summary>Single place that decides whose diary data a caller may see.</summary>
public class AccessService(AppDbContext db, IHttpContextAccessor http)
{
    private ClaimsPrincipal Principal => http.HttpContext!.User;
    public int CurrentUserId => Principal.GetUserId();
    public Role CurrentRole => Principal.GetRole();

    /// <summary>Users whose entries the caller may read: self (Recruit), assigned recruits (Manager) or everyone (Admin).</summary>
    public IQueryable<User> VisibleRecruits()
    {
        var me = CurrentUserId;
        return CurrentRole switch
        {
            Role.Admin => db.Users,
            Role.Manager => db.Users.Where(u => u.Role == Role.Recruit && u.ManagerId == me),
            _ => db.Users.Where(u => u.Id == me),
        };
    }

    /// <summary>Resolves the recruit being viewed. Recruits always get themselves; Managers/Admins must pass a visible recruitId.</summary>
    public async Task<User> ResolveRecruitAsync(int? recruitId)
    {
        if (CurrentRole == Role.Recruit)
            return await db.Users.Include(u => u.Manager).SingleAsync(u => u.Id == CurrentUserId);
        if (recruitId is null)
            throw ApiProblemException.Validation("recruitId", "recruitId is required.");
        return await VisibleRecruits().Include(u => u.Manager).SingleOrDefaultAsync(u => u.Id == recruitId)
            ?? throw ApiProblemException.NotFound("Recruit not found.");
    }

    public IQueryable<T> VisibleEntries<T>() where T : DiaryEntry
    {
        var visibleIds = VisibleRecruits().Select(u => u.Id);
        return db.Set<T>().Where(e => visibleIds.Contains(e.UserId));
    }
}
