package com.codev.diary.security;

import com.codev.diary.users.User;
import com.codev.diary.users.UserRepository;
import java.util.List;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

/** Loads the user on every request so deactivated or deleted accounts are rejected with 401 immediately. */
@Component
public class ActiveUserAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final UserRepository userRepository;

    public ActiveUserAuthenticationConverter(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        User user = parseId(jwt.getSubject())
                .flatMap(userRepository::findById)
                .filter(User::isActive)
                // Guards against an id being reused by another account (e.g. after an in-memory DB restart).
                .filter(u -> u.getEmail().equals(jwt.getClaimAsString(JwtTokenService.EMAIL_CLAIM)))
                .orElseThrow(() -> new InvalidBearerTokenException("Account is inactive or does not exist."));
        AuthenticatedUser principal = AuthenticatedUser.from(user);
        return new UsernamePasswordAuthenticationToken(
                principal, jwt, List.of(new SimpleGrantedAuthority(user.getRole().authority())));
    }

    private static java.util.Optional<Long> parseId(String subject) {
        try {
            return java.util.Optional.of(Long.valueOf(subject));
        } catch (NumberFormatException ex) {
            return java.util.Optional.empty();
        }
    }
}
