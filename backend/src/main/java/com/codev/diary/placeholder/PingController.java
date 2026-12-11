package com.codev.diary.placeholder;

import com.codev.diary.security.RoleExpressions;
import java.security.Principal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Placeholder protected endpoints that exercise the authentication and role-check scaffold. */
@RestController
@RequestMapping("/api")
public class PingController {

    @GetMapping("/ping")
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public PingResponse ping(Principal principal) {
        return new PingResponse("ok", principal.getName());
    }

    @GetMapping("/admin/ping")
    @PreAuthorize(RoleExpressions.ADMIN)
    public PingResponse adminPing(Principal principal) {
        return new PingResponse("ok", principal.getName());
    }
}
