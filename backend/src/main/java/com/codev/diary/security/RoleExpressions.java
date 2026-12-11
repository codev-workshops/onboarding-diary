package com.codev.diary.security;

/** SpEL expressions for {@code @PreAuthorize}; every endpoint must declare one. */
public final class RoleExpressions {

    public static final String ANY_ROLE = "hasAnyRole('RECRUIT','MANAGER','ADMIN')";
    public static final String MANAGER_OR_ADMIN = "hasAnyRole('MANAGER','ADMIN')";
    public static final String ADMIN = "hasRole('ADMIN')";

    private RoleExpressions() {}
}
