package com.teammanager.core.repository;

import com.teammanager.contracts.domain.PlayerStatus;
import com.teammanager.core.domain.Player;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlayerRepository extends JpaRepository<Player, Long> {

    List<Player> findByTeamId(Long teamId);

    List<Player> findByTeamIdOrderByFullNameAsc(Long teamId);

    List<Player> findByTeamIdAndStatus(Long teamId, PlayerStatus status);

    @EntityGraph(attributePaths = {"team", "team.sport", "team.manager"})
    Optional<Player> findByEmail(String email);

    boolean existsByEmail(String email);

    long countByTeamId(Long teamId);

    boolean existsByTeamIdAndJerseyNumberAndIdNot(Long teamId, Integer jerseyNumber, Long id);
}
