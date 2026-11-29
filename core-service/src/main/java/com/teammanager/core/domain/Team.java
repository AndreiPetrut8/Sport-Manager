package com.teammanager.core.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;

@Entity
@Table(name = "teams",
        uniqueConstraints = @UniqueConstraint(name = "uk_team_manager_name", columnNames = {"manager_id", "name"}))
public class Team {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String name;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sport_id", nullable = false)
    private Sport sport;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "manager_id", nullable = false)
    private UserAccount manager;

    /**
     * Optimistic lock. Also force-incremented whenever the roster changes so two managers' sessions
     * (or two requests) cannot both pass the roster-capacity check and exceed the sport's maximum.
     */
    @Version
    private Long version;

    protected Team() {
    }

    public Team(String name, Sport sport, UserAccount manager) {
        this.name = name;
        this.sport = sport;
        this.manager = manager;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Sport getSport() {
        return sport;
    }

    public UserAccount getManager() {
        return manager;
    }

    public Long getVersion() {
        return version;
    }
}
