package com.codev.diary.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void notFoundIs404() {
        ProblemDetail problem = handler.handleNotFound(ResourceNotFoundException.of("Task", 7));
        assertThat(problem.getStatus()).isEqualTo(404);
        assertThat(problem.getDetail()).isEqualTo("Task 7 was not found.");
    }

    @Test
    void conflictAndInvalidTransitionAre409() {
        assertThat(handler.handleConflict(new ConflictException("dup")).getStatus()).isEqualTo(409);
        ProblemDetail transition = handler.handleConflict(InvalidTransitionException.of("DONE", "TODO"));
        assertThat(transition.getStatus()).isEqualTo(409);
        assertThat(transition.getDetail()).isEqualTo("Cannot change status from DONE to TODO.");
    }

    @Test
    void invalidRequestIs400WithOptionalErrors() {
        ProblemDetail plain = handler.handleInvalidRequest(new InvalidRequestException("bad"));
        assertThat(plain.getStatus()).isEqualTo(400);
        assertThat(plain.getProperties()).isNull();

        ProblemDetail withField = handler.handleInvalidRequest(InvalidRequestException.forField("dueDate", "past"));
        assertThat(withField.getProperties())
                .containsEntry(GlobalExceptionHandler.ERRORS, List.of(new FieldErrorDto("dueDate", "past")));
    }

    @Test
    void unauthorizedAndForbidden() {
        assertThat(handler.handleUnauthorized(new UnauthorizedException("no")).getStatus()).isEqualTo(401);
        assertThat(handler.handleAccessDenied(new AccessDeniedException("no")).getStatus()).isEqualTo(403);
    }
}
