namespace OnboardingDiary.Api.Errors;

/// <summary>Thrown to short-circuit a request with a ProblemDetails response.</summary>
public class ApiProblemException(int statusCode, string title, IDictionary<string, string[]>? errors = null) : Exception(title)
{
    public int StatusCode { get; } = statusCode;
    public IDictionary<string, string[]>? Errors { get; } = errors;

    public static ApiProblemException NotFound(string title = "Resource not found.") => new(StatusCodes.Status404NotFound, title);

    public static ApiProblemException Validation(string field, string message) =>
        new(StatusCodes.Status400BadRequest, "One or more validation errors occurred.", new Dictionary<string, string[]> { [field] = [message] });
}
