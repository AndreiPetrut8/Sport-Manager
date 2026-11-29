package com.teammanager.core.security;

import org.springframework.security.oauth2.jwt.Jwt;

public final class CurrentUser {

    private CurrentUser() {
    }

    /** The authenticated account id (JWT subject). */
    public static Long id(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
