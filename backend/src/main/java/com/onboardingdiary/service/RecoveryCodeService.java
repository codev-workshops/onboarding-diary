package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.UserRecoveryCode;
import com.onboardingdiary.repository.UserRecoveryCodeRepository;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** 10 single-use recovery codes ({@code XXXXX-XXXXX}, Crockford Base32), stored as BCrypt hashes. */
@Service
@RequiredArgsConstructor
public class RecoveryCodeService {

    public static final int CODE_COUNT = 10;
    private static final char[] ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final int GROUP = 5;

    private final UserRecoveryCodeRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final BusinessTime businessTime;
    private final SecureRandom random = new SecureRandom();

    /** Replaces all of the user's codes; returns the new plaintext codes (shown once). */
    public List<String> regenerate(UUID userId) {
        repository.deleteByUserIdBulk(userId);
        Instant now = businessTime.now();
        List<String> codes = new ArrayList<>(CODE_COUNT);
        List<UserRecoveryCode> rows = new ArrayList<>(CODE_COUNT);
        for (int i = 0; i < CODE_COUNT; i++) {
            String code = newCode();
            codes.add(code);
            UserRecoveryCode row = new UserRecoveryCode();
            row.setUserId(userId);
            row.setCodeHash(passwordEncoder.encode(normalize(code)));
            row.setCreatedAt(now);
            rows.add(row);
        }
        repository.saveAll(rows);
        return codes;
    }

    /** Consumes a matching unused code; {@code false} when none matches or it was used concurrently. */
    public boolean consume(UUID userId, String code) {
        String normalized = normalize(code);
        if (normalized == null) {
            return false;
        }
        for (UserRecoveryCode row : repository.findByUserIdAndUsedAtIsNull(userId)) {
            if (passwordEncoder.matches(normalized, row.getCodeHash())) {
                return repository.markUsed(row.getId(), businessTime.now()) == 1;
            }
        }
        return false;
    }

    public long remaining(UUID userId) {
        return repository.countByUserIdAndUsedAtIsNull(userId);
    }

    public void deleteAll(UUID userId) {
        repository.deleteByUserIdBulk(userId);
    }

    private String newCode() {
        StringBuilder sb = new StringBuilder(GROUP * 2 + 1);
        for (int i = 0; i < GROUP * 2; i++) {
            if (i == GROUP) {
                sb.append('-');
            }
            sb.append(ALPHABET[random.nextInt(ALPHABET.length)]);
        }
        return sb.toString();
    }

    /** Uppercase, drop separators, and map Crockford look-alikes (I/L → 1, O → 0). */
    static String normalize(String code) {
        if (code == null) {
            return null;
        }
        String cleaned = code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT)
                .replace('I', '1').replace('L', '1').replace('O', '0');
        if (cleaned.length() != GROUP * 2) {
            return null;
        }
        for (char c : cleaned.toCharArray()) {
            if (new String(ALPHABET).indexOf(c) < 0) {
                return null;
            }
        }
        return cleaned;
    }
}
