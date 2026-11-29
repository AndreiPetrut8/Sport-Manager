package com.teammanager.core.repository;

import com.teammanager.core.domain.Team;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface TeamRepository extends JpaRepository<Team, Long> {

    @EntityGraph(attributePaths = "sport")
    List<Team> findByManagerIdOrderByNameAsc(Long managerId);

    @EntityGraph(attributePaths = "sport")
    Optional<Team> findByIdAndManagerId(Long id, Long managerId);

    /**
     * Loads the team and force-increments its version on commit, serializing concurrent roster changes
     * (the second concurrent writer fails with an optimistic-locking error instead of exceeding capacity).
     * No entity graph on purpose: the lock would also apply to the joined, unversioned {@code Sport}.
     */
    @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
    Optional<Team> findWithRosterLockByIdAndManagerId(Long id, Long managerId);

    boolean existsByManagerIdAndNameIgnoreCase(Long managerId, String name);
}
