package com.teammanager.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.teammanager.contracts.domain.UserRole;
import java.time.Instant;
import javax.crypto.SecretKey;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Shared JWT test helper signing HS256 tokens with the exact claim contract of core-service. */
final class JwtTestTokens {

    private JwtTestTokens() {
    }

    static String sign(SecretKey secretKey, Long userId, String email, String displayName, UserRole role) {
        JwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(secretKey));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("team-manager-core")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(3600))
                .subject(String.valueOf(userId))
                .claim("email", email)
                .claim("name", displayName)
                .claim("role", role.name())
                .build();
        String token = encoder.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        assertThat(token).isNotBlank();
        return token;
    }
}
