namespace OnboardingDiary.Api.Entities;

public class User
{
    public int Id { get; set; }
    public string Email { get; set; } = "";
    public string PasswordHash { get; set; } = "";
    public string FullName { get; set; } = "";
    public Role Role { get; set; }
    public string Department { get; set; } = "";
    public DateOnly StartDate { get; set; }
    public int? ManagerId { get; set; }
    public User? Manager { get; set; }
    public List<User> Recruits { get; set; } = [];
    public bool IsActive { get; set; } = true;
    public DateTime CreatedAt { get; set; } = DateTime.UtcNow;
}
