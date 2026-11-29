package com.teammanager.core.repository;

import com.teammanager.contracts.domain.SportCode;
import com.teammanager.contracts.domain.TacticVisibility;
import com.teammanager.core.domain.Tactic;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TacticRepository extends JpaRepository<Tactic, Long> {

    @EntityGraph(attributePaths = {"team", "team.sport", "createdBy"})
    List<Tactic> findByTeamIdOrderByUpdatedAtDesc(Long teamId);

    @EntityGraph(attributePaths = {"team", "team.sport", "createdBy"})
    List<Tactic> findByTeamIdAndVisibilityInOrderByUpdatedAtDesc(Long teamId, Collection<TacticVisibility> visibilities);

    @EntityGraph(attributePaths = {"team", "team.sport", "createdBy"})
    List<Tactic> findByVisibilityOrderByUpdatedAtDesc(TacticVisibility visibility, Pageable pageable);

    @EntityGraph(attributePaths = {"team", "team.sport", "createdBy"})
    List<Tactic> findByVisibilityAndTeamSportCodeOrderByUpdatedAtDesc(
            TacticVisibility visibility, SportCode sportCode, Pageable pageable);
}
