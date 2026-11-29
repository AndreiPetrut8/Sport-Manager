package com.teammanager.core.common;

import java.util.Locale;

public final class Emails {

    private Emails() {
    }

    /** Canonical form used for storage and lookups so "A@x.com" and "a@x.com" are the same identity. */
    public static String normalize(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
