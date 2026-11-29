package com.teammanager.core.service;

import com.teammanager.core.common.ApiException;
import com.teammanager.core.domain.Player;
import com.teammanager.core.domain.UserAccount;
import com.teammanager.core.repository.PlayerRepository;
import com.teammanager.core.repository.UserAccountRepository;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves a player's team membership: an account is a team member when a manager has added a roster entry
 * with the same email. Until then every player-only feature answers 403 PLAYER_NOT_ASSIGNED.
 */
@Service
public class MembershipService {

    public static final String NOT_ASSIGNED_MESSAGE =
            "Trebuie să fii adăugat de un manager într-o echipă înainte să poți folosi această funcție.";

    private final UserAccountRepository users;
    private final PlayerRepository players;

    public MembershipService(UserAccountRepository users, PlayerRepository players) {
        this.users = users;
        this.players = players;
    }

    @Transactional(readOnly = true)
    public UserAccount requireAccount(Long accountId) {
        return users.findById(accountId).orElseThrow(() ->
                new ApiException(HttpStatus.UNAUTHORIZED, "ACCOUNT_NOT_FOUND", "Contul nu mai există."));
    }

    /** Roster entry (with team, sport and manager loaded) for this account, if a manager added it. */
    @Transactional(readOnly = true)
    public Optional<Player> findPlayer(UserAccount account) {
        return players.findByEmail(account.getEmail());
    }

    @Transactional(readOnly = true)
    public Player requirePlayer(Long accountId) {
        UserAccount account = requireAccount(accountId);
        return findPlayer(account).orElseThrow(() ->
                new ApiException(HttpStatus.FORBIDDEN, "PLAYER_NOT_ASSIGNED", NOT_ASSIGNED_MESSAGE));
    }
}
