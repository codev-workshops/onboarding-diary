package com.codev.onboardingdiary.user;

import com.codev.onboardingdiary.common.ApiException;
import com.codev.onboardingdiary.config.AppProperties;
import com.codev.onboardingdiary.security.AppUserDetails;
import com.codev.onboardingdiary.security.CurrentUser;
import com.codev.onboardingdiary.security.LoginThrottle;
import com.codev.onboardingdiary.security.SessionLogin;
import com.codev.onboardingdiary.user.dto.LoginRequest;
import com.codev.onboardingdiary.user.dto.SignupRequest;
import com.codev.onboardingdiary.user.dto.UserResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);
    private static final List<Map<String, String>> DEMO_ACCOUNTS = List.of(
            Map.of("username", "admin", "role", "ADMIN"),
            Map.of("username", "rahul", "role", "MANAGER"),
            Map.of("username", "sarah", "role", "MANAGER"),
            Map.of("username", "ananya", "role", "NEW_RECRUIT"),
            Map.of("username", "daniel", "role", "NEW_RECRUIT"),
            Map.of("username", "meera", "role", "NEW_RECRUIT"));

    private final AuthenticationManager authManager;
    private final SessionLogin sessionLogin;
    private final LoginThrottle throttle;
    private final UserService userService;
    private final AppProperties props;

    public AuthController(AuthenticationManager authManager, SessionLogin sessionLogin, LoginThrottle throttle,
                          UserService userService, AppProperties props) {
        this.authManager = authManager;
        this.sessionLogin = sessionLogin;
        this.throttle = throttle;
        this.userService = userService;
        this.props = props;
    }

    @PostMapping("/login")
    public UserResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest request,
                              HttpServletResponse response) {
        String ip = request.getRemoteAddr();
        if (throttle.isBlocked(req.username(), ip)) {
            log.warn("Login throttled for '{}' from {}", req.username(), ip);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many failed login attempts. Please wait a few minutes and try again.");
        }
        Authentication auth;
        try {
            auth = authManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(req.username(), req.password()));
        } catch (DisabledException ex) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Account is disabled");
        } catch (AuthenticationException ex) {
            throttle.recordFailure(req.username(), ip);
            log.info("Failed login for '{}' from {}", req.username(), ip);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid username or password");
        }
        throttle.recordSuccess(req.username(), ip);
        sessionLogin.establish(auth, request, response);
        AppUserDetails principal = (AppUserDetails) auth.getPrincipal();
        userService.recordLogin(principal.getId());
        log.info("User {} logged in", principal.getUsername());
        return userService.get(principal.getId());
    }

    @PostMapping("/signup")
    public ResponseEntity<UserResponse> signup(@Valid @RequestBody SignupRequest req, HttpServletRequest request,
                                               HttpServletResponse response) {
        User user = userService.signup(req);
        AppUserDetails principal = new AppUserDetails(user);
        sessionLogin.establish(UsernamePasswordAuthenticationToken.authenticated(principal, null,
                principal.getAuthorities()), request, response);
        userService.recordLogin(user.getId());
        return ResponseEntity.created(URI.create("/api/profile")).body(userService.get(user.getId()));
    }

    @GetMapping("/me")
    public UserResponse me() {
        return userService.get(CurrentUser.get().getId());
    }

    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName(), "token", token.getToken());
    }

    @GetMapping("/config")
    public Map<String, Object> config() {
        return Map.of("signupEnabled", props.signup().enabled(), "timezone", props.timezone(),
                "demoAccounts", props.demoHints() ? DEMO_ACCOUNTS : List.of());
    }
}
