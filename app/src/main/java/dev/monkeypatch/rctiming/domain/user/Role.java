package dev.monkeypatch.rctiming.domain.user;

/**
 * The staff roles, which stack: one account can hold any combination. {@link #ADMIN} can do everything the others can
 * plus the club's configuration, {@link #RACE_DIRECTOR} runs the day, and {@link #REFEREE} raises incidents and applies
 * penalties, and {@link #SCRUTINEER} records technical checks from its own screen and reaches nothing else unless the
 * account holds another role (#1156). Competitors have no role because they have no account.
 */
public enum Role {
    ADMIN, RACE_DIRECTOR, REFEREE, SCRUTINEER;

    /** Only officials can sign in (L10, #18). */
    public static final java.util.Set<Role> OFFICIAL_ROLES =
            java.util.EnumSet.of(ADMIN, RACE_DIRECTOR, REFEREE, SCRUTINEER);

    /** The roles that reach the whole of race control and admin; a scrutineer alone is not among them. */
    public static final java.util.Set<Role> STAFF_ROLES = java.util.EnumSet.of(ADMIN, RACE_DIRECTOR, REFEREE);
}
