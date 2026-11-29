package com.teammanager.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.teammanager.contracts.domain.PlayerStatus;
import com.teammanager.contracts.domain.ProposalStatus;
import com.teammanager.contracts.domain.SportCode;
import com.teammanager.contracts.domain.UserRole;
import com.teammanager.core.domain.MatchFixture;
import com.teammanager.core.domain.Player;
import com.teammanager.core.domain.Sport;
import com.teammanager.core.domain.TacticalProposal;
import com.teammanager.core.domain.Team;
import com.teammanager.core.domain.UserAccount;
import com.teammanager.core.repository.MatchFixtureRepository;
import com.teammanager.core.repository.PlayerRepository;
import com.teammanager.core.repository.SportRepository;
import com.teammanager.core.repository.TacticalProposalRepository;
import com.teammanager.core.repository.TeamRepository;
import com.teammanager.core.repository.UserAccountRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
class CoreDatabaseIntegrationTest {

    private static final String DB_URL = TestSupport.freshSqliteUrl();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        TestSupport.register(registry, DB_URL);
    }

    @Autowired
    private SportRepository sportRepository;

    @Autowired
    private UserAccountRepository userRepository;

    @Autowired
    private TeamRepository teamRepository;

    @Autowired
    private PlayerRepository playerRepository;

    @Autowired
    private MatchFixtureRepository matchFixtureRepository;

    @Autowired
    private TacticalProposalRepository tacticalProposalRepository;

    private UserAccount newManager(String email) {
        return userRepository.save(new UserAccount(email, "{noop}hash", "Coach " + email, UserRole.MANAGER));
    }

    @Test
    void persistsMultiSportPolymorphicPlayersAndPendingProposals() {
        Sport football = sportRepository.findByCode(SportCode.FOOTBALL).orElseThrow();
        Sport basketball = sportRepository.findByCode(SportCode.BASKETBALL).orElseThrow();
        UserAccount coach = newManager("coach.alex@test.dev");

        Team footballTeam = teamRepository.save(new Team("FC Universitatea", football, coach));
        Team basketTeam = teamRepository.save(new Team("BC Steaua Nord", basketball, coach));

        Player striker = new Player(footballTeam, "andrei@test.dev", "Andrei Popescu");
        striker.setJerseyNumber(9);
        striker.setPosition("ST");
        striker.setAttributes(Map.of("pace", 88, "finishing", 85, "stamina", 79));
        playerRepository.save(striker);

        Player pointGuard = new Player(basketTeam, "matei@test.dev", "Matei Ionescu");
        pointGuard.setJerseyNumber(4);
        pointGuard.setPosition("PG");
        pointGuard.setAttributes(Map.of("wingspanCm", 196, "threePointPct", 41.5, "assistsPerGame", 7.2));
        playerRepository.save(pointGuard);

        Player reloadedStriker = playerRepository.findById(striker.getId()).orElseThrow();
        Player reloadedPg = playerRepository.findById(pointGuard.getId()).orElseThrow();

        assertThat(reloadedStriker.getStatus()).isEqualTo(PlayerStatus.AVAILABLE);
        assertThat(reloadedStriker.getAttributes()).containsEntry("pace", 88).containsEntry("finishing", 85);
        assertThat(reloadedPg.getAttributes()).containsEntry("wingspanCm", 196);
        assertThatThrownBy(() -> reloadedStriker.getAttributes().put("hack", 99))
                .isInstanceOf(UnsupportedOperationException.class);

        MatchFixture match = matchFixtureRepository.save(
                new MatchFixture(footballTeam, "CS Rapid", Instant.now().plus(3, ChronoUnit.DAYS), true)
        );
        TacticalProposal proposal = tacticalProposalRepository.save(
                new TacticalProposal(match, "4-3-3", List.of(striker.getId()), "High press against slow backline", "tactical-agent")
        );

        assertThat(proposal.getStatus()).isEqualTo(ProposalStatus.PENDING);
        assertThat(tacticalProposalRepository.findByMatchIdAndStatus(match.getId(), ProposalStatus.PENDING))
                .extracting(TacticalProposal::getFormation)
                .contains("4-3-3");
    }

    @Test
    void optimisticLockingPreventsLostUpdatesOnConcurrentEdits() {
        Sport volleyball = sportRepository.findByCode(SportCode.VOLLEYBALL).orElseThrow();
        UserAccount coach = newManager("coach.dana@test.dev");
        Team created = teamRepository.save(new Team("Volei Club", volleyball, coach));

        // Simulate two concurrent coaching sessions loading the exact same version snapshot
        Team sessionOneCopy = teamRepository.findById(created.getId()).orElseThrow();
        Team sessionTwoCopy = teamRepository.findById(created.getId()).orElseThrow();

        sessionOneCopy.setName("Volei Club Seniori");
        teamRepository.saveAndFlush(sessionOneCopy);

        sessionTwoCopy.setName("Volei Club Stale");
        assertThatThrownBy(() -> teamRepository.saveAndFlush(sessionTwoCopy))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }
}
