package com.codev.diary.security;

public enum Role {
    RECRUIT,
    MANAGER,
    ADMIN;

    public String authority() {
        return "ROLE_" + name();
    }
}
