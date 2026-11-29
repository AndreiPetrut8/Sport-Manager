package com.teammanager.contracts.domain;

public enum TacticVisibility {
    /** Only the manager who created it. */
    PRIVATE,
    /** The creator and the players on the tactic's team. */
    TEAM,
    /** Every manager can browse and clone it; the creator's team players can see it. */
    PUBLIC
}
