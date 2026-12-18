using Microsoft.EntityFrameworkCore;

namespace OnboardingDiary.Api.Data;

/// <summary>
/// EnsureCreated() never alters an existing database, so columns added after the first release
/// are added here. Each step is idempotent.
/// </summary>
public static class SchemaUpgrade
{
    public static void Run(AppDbContext db)
    {
        AddColumnIfMissing(db, "TaskEntries", "DueDate", "TEXT NULL");
        AddColumnIfMissing(db, "Issues", "Priority", "TEXT NOT NULL DEFAULT 'P3'");
    }

    private static void AddColumnIfMissing(AppDbContext db, string table, string column, string definition)
    {
        var exists = db.Database
            .SqlQuery<int>($"SELECT COUNT(*) AS \"Value\" FROM pragma_table_info({table}) WHERE name = {column}")
            .Single() > 0;
        if (!exists)
#pragma warning disable EF1002 // Table and column names are constants above, never user input.
            db.Database.ExecuteSqlRaw($"ALTER TABLE \"{table}\" ADD COLUMN \"{column}\" {definition}");
#pragma warning restore EF1002
    }
}
