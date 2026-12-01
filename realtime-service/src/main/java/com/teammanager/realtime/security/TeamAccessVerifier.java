package com.teammanager.realtime.security;

import com.teammanager.realtime.common.ApiException;
import org.springframework.http.HttpStatus;

/**
 * Verifies whether an authenticated user belongs to (or manages) a given team without touching core-db.
 */
public interface TeamAccessVerifier {

    boolean hasTeamAccess(RealtimeUserPrincipal user, Long teamId);

    default void assertTeamAccess(RealtimeUserPrincipal user, Long teamId) {
        if (!hasTeamAccess(user, teamId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "TEAM_ACCESS_DENIED",
                    "Nu ai acces la datele în timp real ale acestei echipe.");
        }
    }
}
