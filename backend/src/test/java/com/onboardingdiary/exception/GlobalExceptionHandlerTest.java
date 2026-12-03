package com.onboardingdiary.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.sql.SQLException;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new DummyController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void mapsValidationErrorWithFieldDetails() throws Exception {
        mockMvc.perform(post("/test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.details[0].field").value("title"))
                .andExpect(jsonPath("$.error.path").value("/test/validate"));
    }

    @Test
    void mapsBusinessConflictWithHumanReadableMessage() throws Exception {
        mockMvc.perform(get("/test/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_STATE_TRANSITION"))
                .andExpect(jsonPath("$.error.message").value("Completed tasks cannot be modified."));
    }

    @Test
    void mapsOptimisticLockingFailureTo409() throws Exception {
        mockMvc.perform(get("/test/optimistic-lock"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OPTIMISTIC_LOCK_CONFLICT"))
                .andExpect(jsonPath("$.error.message").value("This record was updated elsewhere. Reload the latest version before saving."));
    }

    @Test
    void mapsDeadlockAndMariaDbSnapshotConflictTo409() throws Exception {
        for (String path : new String[] {"/test/deadlock", "/test/snapshot-conflict"}) {
            mockMvc.perform(get(path))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("CONCURRENT_MODIFICATION"));
        }
    }

    @Test
    void mapsUnexpectedExceptionTo500WithoutLeakingInternals() throws Exception {
        mockMvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.error.message").value("An unexpected error occurred. Please try again later."));
    }

    @RestController
    static class DummyController {
        record SampleBody(@NotBlank(message = "Title is required") String title) {
        }

        @PostMapping("/test/validate")
        void validate(@Valid @RequestBody SampleBody body) {
        }

        @GetMapping("/test/conflict")
        void conflict() {
            throw new ConflictException("INVALID_STATE_TRANSITION", "Completed tasks cannot be modified.");
        }

        @GetMapping("/test/optimistic-lock")
        void optimisticLock() {
            throw new OptimisticLockingFailureException("Row was updated or deleted");
        }

        @GetMapping("/test/deadlock")
        void deadlock() {
            throw new CannotAcquireLockException("Deadlock found when trying to get lock");
        }

        @GetMapping("/test/snapshot-conflict")
        void snapshotConflict() {
            throw new JpaSystemException(new RuntimeException("JDBC exception",
                    new SQLException("Record has changed since last read in table 'issues'", "HY000", 1020)));
        }

        @GetMapping("/test/boom")
        void boom() {
            throw new RuntimeException("Secret DB stack details");
        }
    }
}
