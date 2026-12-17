using Microsoft.EntityFrameworkCore;
using OnboardingDiary.Api.Entities;

namespace OnboardingDiary.Api.Data;

public class AppDbContext(DbContextOptions<AppDbContext> options) : DbContext(options)
{
    public DbSet<User> Users => Set<User>();
    public DbSet<TaskEntry> Tasks => Set<TaskEntry>();
    public DbSet<Issue> Issues => Set<Issue>();
    public DbSet<Feedback> Feedback => Set<Feedback>();
    public DbSet<Note> Notes => Set<Note>();

    protected override void ConfigureConventions(ModelConfigurationBuilder builder)
    {
        builder.Properties<Enum>().HaveConversion<string>();
    }

    protected override void OnModelCreating(ModelBuilder b)
    {
        b.Entity<User>(e =>
        {
            e.HasIndex(u => u.Email).IsUnique();
            e.Property(u => u.Email).HasMaxLength(254);
            e.Property(u => u.FullName).HasMaxLength(100);
            e.Property(u => u.Department).HasMaxLength(100);
            e.HasOne(u => u.Manager).WithMany(m => m.Recruits)
                .HasForeignKey(u => u.ManagerId).OnDelete(DeleteBehavior.SetNull);
        });

        b.Entity<TaskEntry>(e =>
        {
            e.ToTable("TaskEntries");
            e.Property(x => x.Title).HasMaxLength(150);
            e.Property(x => x.Description).HasMaxLength(2000);
        });
        b.Entity<Issue>(e =>
        {
            e.Property(x => x.Title).HasMaxLength(150);
            e.Property(x => x.Description).HasMaxLength(2000);
            e.Property(x => x.ResolutionNotes).HasMaxLength(2000);
        });
        b.Entity<Feedback>(e =>
        {
            e.ToTable("Feedback");
            e.Property(x => x.Subject).HasMaxLength(150);
            e.Property(x => x.Details).HasMaxLength(4000);
        });
        b.Entity<Note>(e =>
        {
            e.Property(x => x.Title).HasMaxLength(150);
            e.Property(x => x.Content).HasMaxLength(10000);
            e.Property(x => x.Tags).HasMaxLength(400);
        });

        ConfigureEntry<TaskEntry>(b);
        ConfigureEntry<Issue>(b);
        ConfigureEntry<Feedback>(b);
        ConfigureEntry<Note>(b);
    }

    private static void ConfigureEntry<T>(ModelBuilder b) where T : DiaryEntry
    {
        b.Entity<T>().HasOne(x => x.User).WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
        b.Entity<T>().HasIndex(x => new { x.UserId, x.Date });
    }
}
