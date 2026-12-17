using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using OnboardingDiary.Api.Data;
using OnboardingDiary.Api.Entities;
using OnboardingDiary.Api.Errors;
using OnboardingDiary.Api.Services;

namespace OnboardingDiary.Api.Controllers;

/// <summary>
/// Shared CRUD for diary entries. Reads are scoped by <see cref="AccessService"/>; writes are limited to the owning Recruit.
/// Derived controllers add the list action with their own filters.
/// </summary>
[ApiController]
public abstract class EntriesControllerBase<TEntity, TRequest, TDto>(AppDbContext db, AccessService access) : ControllerBase
    where TEntity : DiaryEntry, new()
    where TRequest : class
{
    protected AppDbContext Db => db;

    protected abstract void Apply(TRequest request, TEntity entity);
    protected abstract TDto ToDto(TEntity entity);

    protected async Task<List<TDto>> ListAsync(int? recruitId, DateOnly? from, DateOnly? to,
        Func<IQueryable<TEntity>, IQueryable<TEntity>> filter)
    {
        if (from > to) throw ApiProblemException.Validation("from", "from must be on or before to.");
        var recruit = await access.ResolveRecruitAsync(recruitId);

        var query = db.Set<TEntity>().Where(e => e.UserId == recruit.Id);
        if (from is not null) query = query.Where(e => e.Date >= from);
        if (to is not null) query = query.Where(e => e.Date <= to);

        var items = await filter(query).OrderByDescending(e => e.Date).ThenByDescending(e => e.Id).ToListAsync();
        return items.Select(ToDto).ToList();
    }

    [HttpGet("{id:int}")]
    public async Task<ActionResult<TDto>> Get(int id) =>
        ToDto(await access.VisibleEntries<TEntity>().SingleOrDefaultAsync(e => e.Id == id) ?? throw ApiProblemException.NotFound());

    [HttpPost]
    [Authorize(Roles = nameof(Role.Recruit))]
    public async Task<ActionResult<TDto>> Create(TRequest request)
    {
        var entity = new TEntity { UserId = access.CurrentUserId };
        Apply(request, entity);
        db.Add(entity);
        await db.SaveChangesAsync();
        return CreatedAtAction(nameof(Get), new { id = entity.Id }, ToDto(entity));
    }

    [HttpPut("{id:int}")]
    [Authorize(Roles = nameof(Role.Recruit))]
    public async Task<ActionResult<TDto>> Update(int id, TRequest request)
    {
        var entity = await FindOwnAsync(id);
        Apply(request, entity);
        entity.UpdatedAt = DateTime.UtcNow;
        await db.SaveChangesAsync();
        return ToDto(entity);
    }

    [HttpDelete("{id:int}")]
    [Authorize(Roles = nameof(Role.Recruit))]
    public async Task<IActionResult> Delete(int id)
    {
        db.Remove(await FindOwnAsync(id));
        await db.SaveChangesAsync();
        return NoContent();
    }

    private async Task<TEntity> FindOwnAsync(int id) =>
        await db.Set<TEntity>().SingleOrDefaultAsync(e => e.Id == id && e.UserId == access.CurrentUserId)
        ?? throw ApiProblemException.NotFound();
}
