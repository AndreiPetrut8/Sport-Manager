package com.teammanager.core.dto;

import com.teammanager.contracts.domain.PlayerStatus;
import com.teammanager.contracts.domain.SportCode;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

public final class TeamDtos {

    private TeamDtos() {
    }

    // ---- manager side ----

    public record CreateTeamRequest(
            @NotBlank @Size(max = 120) String name,
            @NotNull SportCode sportCode
    ) {
    }

    public record TeamResponse(Long id, String name, SportCode sportCode, String sportName,
                               int playersOnField, int maxRosterSize, long playerCount) {
    }

    public record AddPlayerRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 120) String fullName
    ) {
    }

    /** Roster view for the owning manager (includes email and whether the player already has an account). */
    public record RosterPlayerResponse(Long id, String email, String fullName, Integer jerseyNumber,
                                       String position, PlayerStatus status, boolean hasAccount) {
    }

    // ---- player side ----

    public record PlayerProfileRequest(
            @Size(max = 48) String position,
            @Min(0) @Max(99) Integer jerseyNumber,
            Map<String, Object> attributes
    ) {
    }

    public record PlayerProfileResponse(Long id, String email, String fullName, String position,
                                        Integer jerseyNumber, PlayerStatus status,
                                        Map<String, Object> attributes, Long teamId, String teamName) {
    }

    /** What a player may see about a teammate (no email). */
    public record TeammateResponse(String fullName, Integer jerseyNumber, String position) {
    }

    public record MyTeamResponse(Long teamId, String teamName, SportCode sportCode, String managerName,
                                 List<TeammateResponse> roster) {
    }
}
