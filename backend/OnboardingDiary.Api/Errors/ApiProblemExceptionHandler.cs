using Microsoft.AspNetCore.Diagnostics;
using Microsoft.AspNetCore.Mvc;

namespace OnboardingDiary.Api.Errors;

public class ApiProblemExceptionHandler(IProblemDetailsService problemDetails) : IExceptionHandler
{
    public async ValueTask<bool> TryHandleAsync(HttpContext http, Exception exception, CancellationToken ct)
    {
        if (exception is not ApiProblemException ex) return false;

        http.Response.StatusCode = ex.StatusCode;
        ProblemDetails problem = ex.Errors is null
            ? new ProblemDetails { Status = ex.StatusCode, Title = ex.Message }
            : new ValidationProblemDetails(ex.Errors) { Status = ex.StatusCode, Title = ex.Message };
        return await problemDetails.TryWriteAsync(new ProblemDetailsContext { HttpContext = http, ProblemDetails = problem, Exception = ex });
    }
}
