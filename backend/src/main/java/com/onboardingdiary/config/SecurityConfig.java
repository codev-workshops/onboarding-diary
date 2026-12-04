package com.onboardingdiary.config;

import com.onboardingdiary.security.JwtAuthenticationFilter;
import com.onboardingdiary.security.RestAccessDeniedHandler;
import com.onboardingdiary.security.RestAuthenticationEntryPoint;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;

    @Value("${app.cors.allowed-origins:http://localhost:5173}")
    private List<String> allowedOrigins;

    @Value("${spring.h2.console.enabled:false}")
    private boolean h2ConsoleEnabled;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers.frameOptions(HeadersConfigurer.FrameOptionsConfig::sameOrigin))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                )
                .authorizeHttpRequests(auth -> {
                    if (h2ConsoleEnabled) {
                        auth.requestMatchers("/h2-console/**").permitAll();
                    }
                    auth
                            .requestMatchers(HttpMethod.POST, "/api/auth/signup", "/api/auth/login",
                                    "/api/auth/login/verify", "/api/auth/login/enrollment/start",
                                    "/api/auth/login/enrollment/confirm", "/api/auth/login/password-change",
                                    "/api/auth/password-reset/request", "/api/auth/password-reset/confirm").permitAll()
                            .requestMatchers(HttpMethod.GET, "/api/auth/options", "/api/auth/password-reset/*").permitAll()
                            .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                            .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
                            .requestMatchers(HttpMethod.POST, "/api/auth/logout").authenticated()
                            .requestMatchers(HttpMethod.GET, "/api/account/me").authenticated()
                            .requestMatchers(HttpMethod.PATCH, "/api/account/me").authenticated()
                            .requestMatchers(HttpMethod.POST, "/api/account/verify-email",
                                    "/api/account/resend-verification").authenticated()
                            .requestMatchers("/api/account/**").hasAnyRole("PENDING", "RECRUIT", "MANAGER", "ADMIN")
                            .requestMatchers("/api/admin/**").hasRole("ADMIN")
                            .requestMatchers(HttpMethod.GET, "/api/recruits/*/checklist-progress").hasAnyRole("RECRUIT", "MANAGER", "ADMIN")
                            .requestMatchers("/api/recruits/**").hasAnyRole("MANAGER", "ADMIN")
                            .requestMatchers(
                                    "/api/departments/**",
                                    "/api/task-categories/**",
                                    "/api/tasks/**",
                                    "/api/issues/**",
                                    "/api/feedback/**",
                                    "/api/notes/**",
                                    "/api/dashboard/**",
                                    "/api/reports/**"
                            ).hasAnyRole("RECRUIT", "MANAGER", "ADMIN")
                            .anyRequest().authenticated();
                })
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        config.setExposedHeaders(List.of("Content-Disposition"));
        config.setAllowCredentials(false);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
