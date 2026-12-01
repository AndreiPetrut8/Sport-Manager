package com.teammanager.realtime.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.teammanager.contracts.domain.UserRole;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class CoreTeamAccessVerifierTest {

    @Test
    void verifiesManagerTeamsAndCachesWithinTtl() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);

        CoreTeamAccessVerifier verifier = new CoreTeamAccessVerifier(
                builder, "http://core-service:8080", Duration.ofSeconds(30), fixedClock);

        server.expect(once(), requestTo("http://core-service:8080/api/v1/me"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer mgr-token"))
                .andRespond(withSuccess("""
                        {
                          "user": {"id": 1, "email": "m@test.dev", "displayName": "M", "role": "MANAGER"},
                          "managedTeams": [{"id": 5}, {"id": 8}]
                        }
                        """, MediaType.APPLICATION_JSON));

        RealtimeUserPrincipal manager = new RealtimeUserPrincipal(1L, "m@test.dev", "M", UserRole.MANAGER, "mgr-token");

        assertThat(verifier.hasTeamAccess(manager, 5L)).isTrue();
        assertThat(verifier.hasTeamAccess(manager, 8L)).isTrue(); // served from cache
        server.verify();
    }

    @Test
    void verifiesPlayerMembershipOnlyWhenStatusIsMember() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);

        CoreTeamAccessVerifier verifier = new CoreTeamAccessVerifier(
                builder, "http://core-service:8080", Duration.ofSeconds(30), fixedClock);

        server.expect(once(), requestTo("http://core-service:8080/api/v1/me"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer pl-token"))
                .andRespond(withSuccess("""
                        {
                          "user": {"id": 2, "email": "p@test.dev", "displayName": "P", "role": "PLAYER"},
                          "membership": {"status": "MEMBER", "teamId": 12}
                        }
                        """, MediaType.APPLICATION_JSON));

        RealtimeUserPrincipal player = new RealtimeUserPrincipal(2L, "p@test.dev", "P", UserRole.PLAYER, "pl-token");
        assertThat(verifier.hasTeamAccess(player, 12L)).isTrue();
        server.verify();
    }
}
