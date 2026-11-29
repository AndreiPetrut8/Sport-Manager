package com.teammanager.core.service;

import com.teammanager.contracts.domain.UserRole;
import com.teammanager.core.common.ApiException;
import com.teammanager.core.common.Emails;
import com.teammanager.core.domain.UserAccount;
import com.teammanager.core.dto.AuthDtos.AuthResponse;
import com.teammanager.core.dto.AuthDtos.LoginRequest;
import com.teammanager.core.dto.AuthDtos.RegisterRequest;
import com.teammanager.core.dto.AuthDtos.UserSummary;
import com.teammanager.core.repository.PlayerRepository;
import com.teammanager.core.repository.UserAccountRepository;
import com.teammanager.core.security.JwtTokenService;
import com.teammanager.core.security.LoginAttemptLimiter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final String BAD_CREDENTIALS_MESSAGE = "Email sau parolă incorectă.";

    private final UserAccountRepository users;
    private final PlayerRepository players;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokens;
    private final LoginAttemptLimiter limiter;
    /** Used to spend the same hashing time when the email is unknown (avoids user enumeration via timing). */
    private final String dummyHash;

    public AuthService(UserAccountRepository users, PlayerRepository players, PasswordEncoder passwordEncoder,
                       JwtTokenService tokens, LoginAttemptLimiter limiter) {
        this.users = users;
        this.players = players;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.limiter = limiter;
        this.dummyHash = passwordEncoder.encode("not-a-real-password");
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = Emails.normalize(request.email());
        if (users.existsByEmail(email)) {
            throw emailTaken();
        }
        // An email already on a roster belongs to a player; it cannot become a manager account.
        if (request.role() == UserRole.MANAGER && players.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_ON_ROSTER",
                    "Acest email a fost deja adăugat ca jucător într-o echipă.");
        }
        UserAccount account = new UserAccount(email, passwordEncoder.encode(request.password()),
                request.displayName().trim(), request.role());
        try {
            users.saveAndFlush(account);
        } catch (DataIntegrityViolationException e) {
            // Two concurrent registrations with the same email: the unique constraint is the arbiter.
            throw emailTaken();
        }
        return toResponse(account);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String email = Emails.normalize(request.email());
        limiter.assertNotLocked(email);

        UserAccount account = users.findByEmail(email).orElse(null);
        boolean valid;
        if (account == null) {
            passwordEncoder.matches(request.password(), dummyHash);
            valid = false;
        } else {
            valid = passwordEncoder.matches(request.password(), account.getPasswordHash());
        }
        if (!valid) {
            limiter.recordFailure(email);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", BAD_CREDENTIALS_MESSAGE);
        }
        limiter.reset(email);
        return toResponse(account);
    }

    private AuthResponse toResponse(UserAccount account) {
        JwtTokenService.IssuedToken token = tokens.issue(account);
        return new AuthResponse(token.value(), "Bearer", token.expiresInSeconds(), toSummary(account));
    }

    static UserSummary toSummary(UserAccount account) {
        return new UserSummary(account.getId(), account.getEmail(), account.getDisplayName(), account.getRole());
    }

    private static ApiException emailTaken() {
        return new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_REGISTERED",
                "Există deja un cont cu acest email.");
    }
}
