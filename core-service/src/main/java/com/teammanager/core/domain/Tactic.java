package com.teammanager.core.domain;

import com.teammanager.contracts.domain.TacticVisibility;
import com.teammanager.core.domain.converter.JsonMapAttributeConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** A formation/tactic created by a manager for one of their teams (sport is derived from the team). */
@Entity
@Table(name = "tactics")
public class Tactic {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "team_id", nullable = false)
    private Team team;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by_id", nullable = false)
    private UserAccount createdBy;

    @Column(nullable = false, length = 120)
    private String name;

    /** e.g. "4-3-3" (football), "2-1-2" (basketball), "5-1" (volleyball). */
    @Column(nullable = false, length = 32)
    private String formation;

    @Column(columnDefinition = "TEXT")
    private String description;

    /** Free-form tactical instructions, e.g. {"pressing":"high","width":"wide"}. */
    @Convert(converter = JsonMapAttributeConverter.class)
    @Column(name = "instructions_json", nullable = false, columnDefinition = "TEXT")
    private Map<String, Object> instructions = Collections.emptyMap();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TacticVisibility visibility;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    protected Tactic() {
    }

    public Tactic(Team team, UserAccount createdBy, String name, String formation, String description,
                  Map<String, Object> instructions, TacticVisibility visibility) {
        this.team = team;
        this.createdBy = createdBy;
        this.createdAt = Instant.now();
        update(name, formation, description, instructions, visibility);
    }

    public final void update(String name, String formation, String description,
                             Map<String, Object> instructions, TacticVisibility visibility) {
        this.name = name;
        this.formation = formation;
        this.description = description;
        this.instructions = (instructions == null || instructions.isEmpty())
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(instructions));
        this.visibility = visibility;
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Team getTeam() {
        return team;
    }

    public UserAccount getCreatedBy() {
        return createdBy;
    }

    public String getName() {
        return name;
    }

    public String getFormation() {
        return formation;
    }

    public String getDescription() {
        return description;
    }

    public Map<String, Object> getInstructions() {
        return instructions;
    }

    public TacticVisibility getVisibility() {
        return visibility;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Long getVersion() {
        return version;
    }
}
