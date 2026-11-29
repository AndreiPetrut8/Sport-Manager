package com.teammanager.core;

import java.util.UUID;
import org.springframework.test.context.DynamicPropertyRegistry;

/** Shared test configuration: a fresh SQLite file per test class and a test-only JWT secret. */
public final class TestSupport {

    public static final String JWT_SECRET = "test-only-secret-test-only-secret-test-only-secret";

    private TestSupport() {
    }

    /** Evaluated once per test class (store it in a static final field). */
    public static String freshSqliteUrl() {
        return "jdbc:sqlite:./target/core-it-" + UUID.randomUUID()
                + ".db?journal_mode=WAL&busy_timeout=5000&foreign_keys=on";
    }

    public static void register(DynamicPropertyRegistry registry, String sqliteUrl) {
        registry.add("SQLITE_URL", () -> sqliteUrl);
        registry.add("JWT_SECRET", () -> JWT_SECRET);
        registry.add("app.messaging.broker-enabled", () -> "false");
    }
}
