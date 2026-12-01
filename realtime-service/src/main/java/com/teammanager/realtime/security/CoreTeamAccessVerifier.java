package com.teammanager.realtime.security;

import com.teammanager.contracts.domain.UserRole;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Resolves a user's accessible team IDs by calling {@code core-service} ({@code GET /api/v1/me})
 * with the caller's Bearer JWT, keeping realtime-service completely decoupled from core-db.
 * Results are cached briefly in memory to avoid adding HTTP latency to every chat frame.
 */
@Service
public class CoreTeamAccessVerifier implements TeamAccessVerifier {

    private static final Logger log = LoggerFactory.getLogger(CoreTeamAccessVerifier.class);

    private record CachedTeams(Set<Long> teamIds, Instant expiresAt) {
    }

    private final RestClient restClient;
    private final Duration cacheTtl;
    private final Clock clock;
    private final ConcurrentHashMap<Long, CachedTeams> cache = new ConcurrentHashMap<>();

    @Autowired
    public CoreTeamAccessVerifier(@Value("${app.core-service.base-url:http://localhost:8080}") String coreBaseUrl,
                                  @Value("${app.core-service.membership-cache-seconds:30}") long cacheSeconds) {
        this(RestClient.builder(), coreBaseUrl, Duration.ofSeconds(cacheSeconds), Clock.systemUTC());
    }

    CoreTeamAccessVerifier(RestClient.Builder restClientBuilder, String coreBaseUrl, Duration cacheTtl, Clock clock) {
        this.restClient = restClientBuilder.baseUrl(coreBaseUrl).build();
        this.cacheTtl = cacheTtl;
        this.clock = clock;
    }

    @Override
    public boolean hasTeamAccess(RealtimeUserPrincipal user, Long teamId) {
        if (user == null || teamId == null || teamId <= 0) {
            return false;
        }
        Instant now = clock.instant();
        CachedTeams cached = cache.get(user.userId());
        if (cached != null && cached.expiresAt().isAfter(now)) {
            if (cached.teamIds().contains(teamId)) {
                return true;
            }
            // Refresh once on a miss in case the manager just created a team or added the player.
        }
        Set<Long> resolved = fetchTeamsFromCore(user);
        if (resolved == null) {
            return false;
        }
        cache.put(user.userId(), new CachedTeams(resolved, now.plus(cacheTtl)));
        return resolved.contains(teamId);
    }

    private Set<Long> fetchTeamsFromCore(RealtimeUserPrincipal user) {
        try {
            CoreMePayload payload = restClient.get()
                    .uri("/api/v1/me")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + user.tokenValue())
                    .retrieve()
                    .body(CoreMePayload.class);
            if (payload == null) {
                return Set.of();
            }
            Set<Long> teams = new HashSet<>();
            if (user.role() == UserRole.MANAGER && payload.managedTeams() != null) {
                for (CoreTeamSummary team : payload.managedTeams()) {
                    if (team != null && team.id() != null) {
                        teams.add(team.id());
                    }
                }
            } else if (payload.membership() != null
                    && "MEMBER".equals(payload.membership().status())
                    && payload.membership().teamId() != null) {
                teams.add(payload.membership().teamId());
            }
            return Set.copyOf(teams);
        } catch (RestClientException ex) {
            log.warn("Failed to verify team membership via core-service for userId={}: {}",
                    user.userId(), ex.getMessage());
            return null;
        }
    }

    record CoreMePayload(CoreMembership membership, List<CoreTeamSummary> managedTeams) {
    }

    record CoreMembership(String status, Long teamId) {
    }

    record CoreTeamSummary(Long id) {
    }
}
