package com.teammanager.realtime;

import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.teammanager.contracts.domain.UserRole;
import com.teammanager.realtime.security.TeamAccessVerifier;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class RealtimeSecurityIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SecretKey jwtSecretKey;

    @MockitoBean
    private TeamAccessVerifier teamAccessVerifier;

    @BeforeEach
    void setupVerifier() {
        doCallRealMethod().when(teamAccessVerifier).assertTeamAccess(argThat(u -> u != null), eq(42L));
        doCallRealMethod().when(teamAccessVerifier).assertTeamAccess(argThat(u -> u != null), eq(99L));
        when(teamAccessVerifier.hasTeamAccess(argThat(u -> u != null && Long.valueOf(10L).equals(u.userId())), eq(42L)))
                .thenReturn(true);
        when(teamAccessVerifier.hasTeamAccess(argThat(u -> u != null && Long.valueOf(10L).equals(u.userId())), eq(99L)))
                .thenReturn(false);
    }

    @Test
    void restEndpointsRequireValidJwtAndEnforceTeamMembership() throws Exception {
        mvc.perform(get("/api/v1/realtime/teams/42/alerts")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/realtime/teams/42/chat")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/realtime/teams/42/presence")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/realtime/teams/42/alerts").header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized());

        String token = JwtTestTokens.sign(jwtSecretKey, 10L, "coach@test.dev", "Antrenor Alex", UserRole.MANAGER);

        mvc.perform(get("/api/v1/realtime/teams/42/alerts").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/realtime/teams/42/chat").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/realtime/teams/42/presence").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/realtime/teams/99/alerts").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("TEAM_ACCESS_DENIED")));
        mvc.perform(get("/api/v1/realtime/teams/99/chat").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("TEAM_ACCESS_DENIED")));
        mvc.perform(get("/api/v1/realtime/teams/99/presence").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("TEAM_ACCESS_DENIED")));
    }
}
