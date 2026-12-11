package com.codev.diary.auth;

import com.codev.diary.users.UserProfileDto;

public record AuthResponse(
        String accessToken, String refreshToken, String tokenType, long expiresIn, UserProfileDto user) {

    static final String BEARER = "Bearer";
}
