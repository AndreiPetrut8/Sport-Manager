package com.teammanager.core;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/** End-to-end HTTP flows (real JWTs, real security chain, SQLite) for auth, roster gating and tactics. */
@SpringBootTest
@AutoConfigureMockMvc
class ApiFlowIntegrationTest {

    private static final String DB_URL = TestSupport.freshSqliteUrl();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        TestSupport.register(registry, DB_URL);
    }

    @Autowired
    private MockMvc mvc;

    // ---------------------------------------------------------------- auth

    @Test
    void registerLoginAndMe() throws Exception {
        String email = unique("mgr");
        String token = registerAndGetToken(email, "MANAGER");

        send(post("/api/v1/auth/register"), null, Map.of("email", email, "password", "password123",
                "displayName", "Dup", "role", "MANAGER"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("EMAIL_ALREADY_REGISTERED")));

        send(post("/api/v1/auth/login"), null, Map.of("email", email, "password", "wrong-password"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("INVALID_CREDENTIALS")));

        // email is case-insensitive
        send(post("/api/v1/auth/login"), null, Map.of("email", email.toUpperCase(), "password", "password123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());

        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());

        mvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role", is("MANAGER")))
                .andExpect(jsonPath("$.managedTeams", hasSize(0)));

        send(post("/api/v1/auth/register"), null, Map.of("email", "not-an-email", "password", "short",
                "displayName", "", "role", "PLAYER"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("VALIDATION_ERROR")));
    }

    @Test
    void repeatedFailedLoginsLockTheAccountTemporarily() throws Exception {
        String email = unique("lock");
        registerAndGetToken(email, "PLAYER");
        for (int i = 0; i < 5; i++) {
            send(post("/api/v1/auth/login"), null, Map.of("email", email, "password", "bad-password-" + i))
                    .andExpect(status().isUnauthorized());
        }
        // even the correct password is refused while locked
        send(post("/api/v1/auth/login"), null, Map.of("email", email, "password", "password123"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code", is("TOO_MANY_LOGIN_ATTEMPTS")));
    }

    // ------------------------------------------------------ roster gating

    @Test
    void playerHasNoAccessUntilAddedByManager() throws Exception {
        String managerToken = registerAndGetToken(unique("coach"), "MANAGER");
        String playerEmail = unique("player");
        String playerToken = registerAndGetToken(playerEmail, "PLAYER");

        mvc.perform(get("/api/v1/me").header("Authorization", bearer(playerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.membership.status", is("NOT_ADDED")))
                .andExpect(jsonPath("$.membership.message").isNotEmpty());
        mvc.perform(get("/api/v1/me/player-profile").header("Authorization", bearer(playerToken)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("PLAYER_NOT_ASSIGNED")));
        mvc.perform(get("/api/v1/me/team/tactics").header("Authorization", bearer(playerToken)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("PLAYER_NOT_ASSIGNED")));

        long teamId = createTeam(managerToken, "Echipa " + UUID.randomUUID(), "FOOTBALL");
        send(post("/api/v1/teams/" + teamId + "/players"), managerToken,
                Map.of("email", playerEmail, "fullName", "Ion Popescu"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.hasAccount", is(true)));

        mvc.perform(get("/api/v1/me").header("Authorization", bearer(playerToken)))
                .andExpect(jsonPath("$.membership.status", is("MEMBER")))
                .andExpect(jsonPath("$.membership.teamId", is((int) teamId)));

        send(put("/api/v1/me/player-profile"), playerToken,
                Map.of("position", "ST", "jerseyNumber", 9, "attributes", Map.of("pace", 88)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.position", is("ST")))
                .andExpect(jsonPath("$.jerseyNumber", is(9)))
                .andExpect(jsonPath("$.attributes.pace", is(88)));

        // a teammate added BEFORE registering links automatically on registration, then hits the jersey rule
        String mateEmail = unique("mate");
        send(post("/api/v1/teams/" + teamId + "/players"), managerToken,
                Map.of("email", mateEmail, "fullName", "Vlad Ionescu"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.hasAccount", is(false)));
        String mateToken = registerAndGetToken(mateEmail, "PLAYER");
        send(put("/api/v1/me/player-profile"), mateToken, Map.of("position", "GK", "jerseyNumber", 9))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("JERSEY_NUMBER_TAKEN")));
        send(put("/api/v1/me/player-profile"), mateToken, Map.of("position", "GK", "jerseyNumber", 1))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/me/team").header("Authorization", bearer(mateToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roster", hasSize(2)))
                .andExpect(jsonPath("$.roster[0].email").doesNotExist());

        // role separation
        mvc.perform(get("/api/v1/teams").header("Authorization", bearer(playerToken)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/me/player-profile").header("Authorization", bearer(managerToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void rosterRulesAndTeamOwnership() throws Exception {
        String managerToken = registerAndGetToken(unique("coach"), "MANAGER");
        String otherManagerToken = registerAndGetToken(unique("coach"), "MANAGER");
        long teamId = createTeam(managerToken, "Echipa " + UUID.randomUUID(), "VOLLEYBALL");
        String playerEmail = unique("p");

        send(post("/api/v1/teams/" + teamId + "/players"), managerToken,
                Map.of("email", playerEmail, "fullName", "A B")).andExpect(status().isCreated());
        send(post("/api/v1/teams/" + teamId + "/players"), managerToken,
                Map.of("email", playerEmail.toUpperCase(), "fullName", "A B again"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("PLAYER_ALREADY_ON_A_TEAM")));

        String managerEmail = unique("othermgr");
        registerAndGetToken(managerEmail, "MANAGER");
        send(post("/api/v1/teams/" + teamId + "/players"), managerToken,
                Map.of("email", managerEmail, "fullName", "Not A Player"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("EMAIL_BELONGS_TO_MANAGER")));

        send(post("/api/v1/teams/" + teamId + "/players"), managerToken, Map.of("email", "bad", "fullName", "X"))
                .andExpect(status().isBadRequest());

        // another manager cannot see or change this team (404 so ids do not leak)
        mvc.perform(get("/api/v1/teams/" + teamId + "/players").header("Authorization", bearer(otherManagerToken)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code", is("TEAM_NOT_FOUND")));
        send(post("/api/v1/teams/" + teamId + "/players"), otherManagerToken,
                Map.of("email", unique("x"), "fullName", "Y")).andExpect(status().isNotFound());

        // an email already on a roster cannot register as a manager
        send(post("/api/v1/auth/register"), null, Map.of("email", playerEmail, "password", "password123",
                "displayName", "Sneaky", "role", "MANAGER"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("EMAIL_ON_ROSTER")));

        mvc.perform(get("/api/v1/teams/" + teamId + "/players").header("Authorization", bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].hasAccount", is(false)));
    }

    // ------------------------------------------------------------ tactics

    @Test
    void tacticsVisibilityCloneAndOwnership() throws Exception {
        String managerA = registerAndGetToken(unique("a"), "MANAGER");
        String managerB = registerAndGetToken(unique("b"), "MANAGER");
        long teamA = createTeam(managerA, "Team A " + UUID.randomUUID(), "FOOTBALL");
        long teamBFootball = createTeam(managerB, "Team B " + UUID.randomUUID(), "FOOTBALL");
        long teamBBasket = createTeam(managerB, "Basket B " + UUID.randomUUID(), "BASKETBALL");

        String playerEmail = unique("pl");
        String playerToken = registerAndGetToken(playerEmail, "PLAYER");
        send(post("/api/v1/teams/" + teamA + "/players"), managerA, Map.of("email", playerEmail, "fullName", "P L"))
                .andExpect(status().isCreated());

        long privateId = createTactic(managerA, teamA, "Secret", "5-4-1", "PRIVATE");
        createTactic(managerA, teamA, "Team only", "4-4-2", "TEAM");
        long publicId = createTactic(managerA, teamA, "Open press", "4-3-3", "PUBLIC");

        send(post("/api/v1/teams/" + teamA + "/tactics"), managerA, tactic("Bad", "433", "PUBLIC"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.formation").isNotEmpty());

        // player sees TEAM + PUBLIC of own team, never PRIVATE
        mvc.perform(get("/api/v1/me/team/tactics").header("Authorization", bearer(playerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(get("/api/v1/tactics/" + privateId).header("Authorization", bearer(playerToken)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/tactics/" + publicId).header("Authorization", bearer(playerToken)))
                .andExpect(status().isOk());

        // other managers browse only PUBLIC tactics and cannot open PRIVATE ones
        mvc.perform(get("/api/v1/tactics/public?sport=FOOTBALL").header("Authorization", bearer(managerB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id==" + publicId + ")].ownedByMe", contains(false)));
        mvc.perform(get("/api/v1/tactics/public?sport=BASKETBALL").header("Authorization", bearer(managerB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id==" + publicId + ")]", hasSize(0)));
        mvc.perform(get("/api/v1/tactics/" + privateId).header("Authorization", bearer(managerB)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/tactics/public").header("Authorization", bearer(playerToken)))
                .andExpect(status().isForbidden());

        // not the owner -> cannot edit/delete a public tactic
        send(put("/api/v1/tactics/" + publicId), managerB, tactic("Hijack", "4-3-3", "PUBLIC"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("NOT_TACTIC_OWNER")));
        mvc.perform(delete("/api/v1/tactics/" + publicId).header("Authorization", bearer(managerB)))
                .andExpect(status().isForbidden());

        // clone: same sport OK (copy is PRIVATE and owned by B), different sport rejected
        mvc.perform(post("/api/v1/tactics/" + publicId + "/clone?teamId=" + teamBFootball)
                        .header("Authorization", bearer(managerB)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.visibility", is("PRIVATE")))
                .andExpect(jsonPath("$.ownedByMe", is(true)))
                .andExpect(jsonPath("$.teamId", is((int) teamBFootball)));
        mvc.perform(post("/api/v1/tactics/" + publicId + "/clone?teamId=" + teamBBasket)
                        .header("Authorization", bearer(managerB)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("SPORT_MISMATCH")));

        // owner can update and delete
        send(put("/api/v1/tactics/" + publicId), managerA, tactic("Open press v2", "4-2-3-1", "TEAM"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.formation", is("4-2-3-1")));
        mvc.perform(delete("/api/v1/tactics/" + publicId).header("Authorization", bearer(managerA)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/tactics/" + publicId).header("Authorization", bearer(managerA)))
                .andExpect(status().isNotFound());
    }

    @Test
    void sportsCatalogIsPublicButOtherApisNeedAToken() throws Exception {
        mvc.perform(get("/api/v1/sports")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/teams")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/tactics/1")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").header("Authorization", "Bearer not.a.jwt")).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------ helpers

    private String registerAndGetToken(String email, String role) throws Exception {
        MvcResult result = send(post("/api/v1/auth/register"), null,
                Map.of("email", email, "password", "password123", "displayName", "User " + email, "role", role))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.token");
    }

    private long createTeam(String token, String name, String sport) throws Exception {
        MvcResult result = send(post("/api/v1/teams"), token, Map.of("name", name, "sportCode", sport))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private long createTactic(String token, long teamId, String name, String formation, String visibility)
            throws Exception {
        MvcResult result = send(post("/api/v1/teams/" + teamId + "/tactics"), token,
                tactic(name, formation, visibility))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private static Map<String, Object> tactic(String name, String formation, String visibility) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("formation", formation);
        body.put("description", "desc");
        body.put("instructions", Map.of("pressing", "high"));
        body.put("visibility", visibility);
        return body;
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, Object body) throws Exception {
        request.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body));
        if (token != null) {
            request.header("Authorization", bearer(token));
        }
        return mvc.perform(request);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@test.dev";
    }
}
