package com.onboardingdiary.security;

import com.onboardingdiary.domain.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class JwtService {

    public static final String CLAIM_IAT_MS = "iat_ms";
    public static final String CLAIM_ROLE = "role";

    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-ms:86400000}") long expirationMs
    ) {
        if (!StringUtils.hasText(secret) || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("app.jwt.secret must be configured with at least 32 bytes (256 bits)");
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    public String generateToken(User user) {
        return generateToken(user, Instant.now());
    }

    public String generateToken(User user, Instant issuedAt) {
        long iatMs = issuedAt.toEpochMilli();
        Date issuedDate = Date.from(issuedAt);
        Date expiryDate = new Date(iatMs + expirationMs);

        return Jwts.builder()
                .subject(user.getId().toString())
                .issuedAt(issuedDate)
                .expiration(expiryDate)
                .claim(CLAIM_IAT_MS, iatMs)
                .claim(CLAIM_ROLE, user.getRole().name())
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    public ParsedToken parseToken(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            UUID userId = UUID.fromString(claims.getSubject());
            Long iatMs = claims.get(CLAIM_IAT_MS, Long.class);
            if (iatMs == null && claims.getIssuedAt() != null) {
                iatMs = claims.getIssuedAt().getTime();
            }
            if (iatMs == null) {
                throw new JwtException("Missing iat_ms claim");
            }
            return new ParsedToken(userId, iatMs);
        } catch (IllegalArgumentException ex) {
            throw new JwtException("Invalid JWT subject", ex);
        }
    }

    public record ParsedToken(UUID userId, long issuedAtMs) {
    }
}
