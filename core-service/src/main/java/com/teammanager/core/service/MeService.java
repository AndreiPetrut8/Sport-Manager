package com.teammanager.core.service;

import com.teammanager.contracts.domain.UserRole;
import com.teammanager.core.domain.Player;
import com.teammanager.core.domain.UserAccount;
import com.teammanager.core.dto.MeDtos.MeResponse;
import com.teammanager.core.dto.MeDtos.Membership;
import com.teammanager.core.dto.MeDtos.MembershipStatus;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MeService {

    private final MembershipService membership;
    private final TeamService teamService;

    public MeService(MembershipService membership, TeamService teamService) {
        this.membership = membership;
        this.teamService = teamService;
    }

    @Transactional(readOnly = true)
    public MeResponse me(Long accountId) {
        UserAccount account = membership.requireAccount(accountId);
        var user = AuthService.toSummary(account);
        if (account.getRole() == UserRole.MANAGER) {
            return new MeResponse(user, null, teamService.myTeams(accountId));
        }
        Optional<Player> player = membership.findPlayer(account);
        Membership info = player
                .map(p -> new Membership(MembershipStatus.MEMBER, p.getTeam().getId(), p.getTeam().getName(),
                        p.getTeam().getSport().getCode(), p.getTeam().getManager().getDisplayName(), null))
                .orElseGet(() -> new Membership(MembershipStatus.NOT_ADDED, null, null, null, null,
                        MembershipService.NOT_ASSIGNED_MESSAGE));
        return new MeResponse(user, info, null);
    }
}
