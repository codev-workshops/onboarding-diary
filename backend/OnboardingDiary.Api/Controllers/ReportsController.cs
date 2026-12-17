using System.ComponentModel.DataAnnotations;
using Microsoft.AspNetCore.Mvc;
using OnboardingDiary.Api.Services;

namespace OnboardingDiary.Api.Controllers;

public sealed class ReportQuery : IValidatableObject
{
    public const int MaxDays = 366;

    public int? RecruitId { get; init; }
    [Required, EnumDataType(typeof(ReportType))] public ReportType? Type { get; init; }
    [Required, EnumDataType(typeof(ReportFormat))] public ReportFormat? Format { get; init; }
    [Required] public DateOnly? From { get; init; }
    [Required] public DateOnly? To { get; init; }

    public IEnumerable<ValidationResult> Validate(ValidationContext context)
    {
        if (From is null || To is null) yield break;
        if (From > To)
            yield return new ValidationResult("From must be on or before To.", [nameof(From)]);
        else if (To.Value.DayNumber - From.Value.DayNumber >= MaxDays)
            yield return new ValidationResult($"The date range cannot exceed {MaxDays} days.", [nameof(To)]);
    }
}

[ApiController]
[Route("api/reports")]
public class ReportsController(AccessService access, ReportService reports) : ControllerBase
{
    [HttpGet]
    public async Task<IActionResult> Get([FromQuery] ReportQuery q)
    {
        var recruit = await access.ResolveRecruitAsync(q.RecruitId);
        var data = await reports.LoadAsync(recruit, q.Type!.Value, q.From!.Value, q.To!.Value, User.Identity?.Name ?? "unknown");
        var format = q.Format!.Value;
        return format == ReportFormat.Pdf
            ? File(PdfReportWriter.Write(data), "application/pdf", ReportService.FileName(data, format))
            : File(CsvReportWriter.Write(data), "text/csv; charset=utf-8", ReportService.FileName(data, format));
    }
}
