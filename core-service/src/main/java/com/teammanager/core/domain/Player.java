package com.teammanager.core.domain;

import com.teammanager.contracts.domain.PlayerStatus;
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
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Roster entry created by a manager (email + name). The player gains access when an account with the same
 * email exists (before or after being added). A player belongs to at most one team (unique email).
 */
@Entity
@Table(name = "players",
        uniqueConstraints = @UniqueConstraint(name = "uk_player_team_jersey", columnNames = {"team_id", "jersey_number"}))
public class Player {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "team_id", nullable = false)
    private Team team;

    /** Sensitive PII: stripped by mcp-server before reaching any external LLM. */
    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Column(nullable = false, length = 120)
    private String fullName;

    /** Chosen by the player in settings; NULL until set (multiple NULLs are allowed by the unique constraint). */
    @Column(name = "jersey_number")
    private Integer jerseyNumber;

    @Column(length = 48)
    private String position;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private PlayerStatus status = PlayerStatus.AVAILABLE;

    /** Polymorphic sport-specific metrics, kept as an unmodifiable snapshot for thread-safe reads. */
    @Convert(converter = JsonMapAttributeConverter.class)
    @Column(name = "attributes_json", nullable = false, columnDefinition = "TEXT")
    private Map<String, Object> attributes = Collections.emptyMap();

    @Version
    private Long version;

    protected Player() {
    }

    public Player(Team team, String email, String fullName) {
        this.team = team;
        this.email = email;
        this.fullName = fullName;
    }

    public Long getId() {
        return id;
    }

    public Team getTeam() {
        return team;
    }

    public String getEmail() {
        return email;
    }

    public String getFullName() {
        return fullName;
    }

    public Integer getJerseyNumber() {
        return jerseyNumber;
    }

    public void setJerseyNumber(Integer jerseyNumber) {
        this.jerseyNumber = jerseyNumber;
    }

    public String getPosition() {
        return position;
    }

    public void setPosition(String position) {
        this.position = position;
    }

    public PlayerStatus getStatus() {
        return status;
    }

    public void setStatus(PlayerStatus status) {
        this.status = status;
    }

    public Map<String, Object> getAttributes() {
        return attributes;
    }

    public final void setAttributes(Map<String, Object> attributes) {
        this.attributes = (attributes == null || attributes.isEmpty())
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(attributes));
    }

    public Long getVersion() {
        return version;
    }
}
