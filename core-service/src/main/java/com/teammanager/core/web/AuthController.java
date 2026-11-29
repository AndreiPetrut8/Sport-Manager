package com.teammanager.core.web;

import com.teammanager.core.dto.AuthDtos.AuthResponse;
import com.teammanager.core.dto.AuthDtos.LoginRequest;
import com.teammanager.core.dto.AuthDtos.RegisterRequest;
import com.teammanager.core.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Auth", description = "Register and login (public endpoints). Both return a JWT.")
@SecurityRequirements
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an account (role MANAGER or PLAYER) and receive a JWT",
            description = "A PLAYER can register any time but has no team access until a manager adds the same "
                    + "email to a roster. 409 EMAIL_ALREADY_REGISTERED if the email is taken.")
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/login")
    @Operation(summary = "Login with email and password and receive a JWT",
            description = "401 INVALID_CREDENTIALS on failure; 429 TOO_MANY_LOGIN_ATTEMPTS after repeated failures.")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }
}
