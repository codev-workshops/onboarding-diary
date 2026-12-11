package com.codev.diary.auth;

import jakarta.validation.constraints.Size;

public record LogoutRequest(@Size(max = 200) String refreshToken) {}
