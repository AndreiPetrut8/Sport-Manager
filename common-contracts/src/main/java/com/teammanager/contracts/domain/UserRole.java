package com.teammanager.contracts.domain;

/**
 * Role carried in the JWT "role" claim (authority ROLE_MANAGER / ROLE_PLAYER).
 * Shared so the chat and MCP services interpret tokens identically.
 */
public enum UserRole {
    MANAGER,
    PLAYER
}
