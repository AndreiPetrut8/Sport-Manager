package com.teammanager.core.dto;

import com.teammanager.contracts.domain.SportCode;
import java.util.List;

public final class MeDtos {

    private MeDtos() {
    }

    public enum MembershipStatus {
        /** Player is on a team's roster. */
        MEMBER,
        /** Player account exists but no manager has added this email to a team yet. */
        NOT_ADDED
    }

    public record Membership(MembershipStatus status, Long teamId, String teamName, SportCode sportCode,
                             String managerName, String message) {
    }

    /**
     * {@code membership} is set for players; {@code managedTeams} is set for managers.
     */
    public record MeResponse(AuthDtos.UserSummary user, Membership membership,
                             List<TeamDtos.TeamResponse> managedTeams) {
    }
}
