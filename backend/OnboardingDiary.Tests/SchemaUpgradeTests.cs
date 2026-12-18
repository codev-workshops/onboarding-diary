using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using OnboardingDiary.Api.Data;
using OnboardingDiary.Api.Entities;

namespace OnboardingDiary.Tests;

public class SchemaUpgradeTests
{
    [Fact]
    public void Adds_new_columns_to_a_database_created_before_them_and_keeps_rows()
    {
        using var connection = new SqliteConnection("Data Source=:memory:");
        connection.Open();
        using var db = new AppDbContext(new DbContextOptionsBuilder<AppDbContext>().UseSqlite(connection).Options);
        db.Database.EnsureCreated();
        db.Database.ExecuteSqlRaw("""
            ALTER TABLE "TaskEntries" DROP COLUMN "DueDate";
            ALTER TABLE "Issues" DROP COLUMN "Priority";
            INSERT INTO "Users" ("Email","PasswordHash","FullName","Role","Department","StartDate","IsActive","CreatedAt")
                VALUES ('a@b.c','x','A','Recruit','Eng','2026-01-01',1,'2026-01-01');
            INSERT INTO "Issues" ("Title","Description","Severity","Status","UserId","Date","CreatedAt","UpdatedAt")
                VALUES ('Old','d','Low','Open',1,'2026-01-02','2026-01-02','2026-01-02');
            INSERT INTO "TaskEntries" ("Title","Category","Status","Priority","UserId","Date","CreatedAt","UpdatedAt")
                VALUES ('Old task','Setup','NotStarted','Low',1,'2026-01-02','2026-01-02','2026-01-02');
            """);

        SchemaUpgrade.Run(db);
        SchemaUpgrade.Run(db);

        Assert.Equal(IssuePriority.P3, db.Issues.Single().Priority);
        Assert.Null(db.Tasks.Single().DueDate);
    }
}
