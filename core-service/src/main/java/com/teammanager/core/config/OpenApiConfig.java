package com.teammanager.core.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    private static final String BEARER = "bearerAuth";

    @Bean
    public OpenAPI coreServiceOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Team Manager - Core Business Service API")
                        .version("0.2.0")
                        .description("""
                                Server 1 (Port 8080): single source of truth for users, teams, rosters and tactics.

                                Authentication: `POST /api/v1/auth/register` or `/login` returns a JWT. \
                                Click **Authorize** and paste the token (without the `Bearer ` prefix).

                                Errors are RFC 9457 problem JSON with a stable `code` field."""))
                .components(new Components().addSecuritySchemes(BEARER,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}
