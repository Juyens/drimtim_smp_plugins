package dev.drimtim.smpinvites.invite;

import java.time.Instant;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * Someone allowed on the server, whether or not they have joined yet.
 *
 * @param name name as typed in the invite, replaced by the real one on first join
 * @param inviterKey key of the member who invited them, or null if staff added them
 * @param extraInvites invites granted on top of the configured default
 * @param forfeitedInvites invites spent on members who were later removed
 */
public record Member(
        String name,
        @Nullable String inviterKey,
        Instant invitedAt,
        @Nullable Instant joinedAt,
        int extraInvites,
        int forfeitedInvites) {

    /**
     * Returns the identity of a name. The server runs in offline mode, where UUIDs
     * depend on capitalization, so members are identified by lowercase name instead.
     */
    public static String keyOf(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    public static Member pending(String name, @Nullable String inviterKey, Instant invitedAt) {
        return new Member(name, inviterKey, invitedAt, null, 0, 0);
    }

    public static Member joined(String name, Instant joinedAt) {
        return new Member(name, null, joinedAt, joinedAt, 0, 0);
    }

    public String key() {
        return keyOf(name);
    }

    public boolean hasJoined() {
        return joinedAt != null;
    }
}
