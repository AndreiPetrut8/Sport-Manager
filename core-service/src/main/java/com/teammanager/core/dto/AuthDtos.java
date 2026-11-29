package com.teammanager.core.dto;

import com.teammanager.contracts.domain.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 8, max = 72, message = "Parola trebuie să aibă între 8 și 72 de caractere") String password,
            @NotBlank @Size(max = 120) String displayName,
            @NotNull UserRole role
    ) {
    }

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {
    }

    public record UserSummary(Long id, String email, String displayName, UserRole role) {
    }

    public record AuthResponse(String token, String tokenType, long expiresInSeconds, UserSummary user) {
    }
}
