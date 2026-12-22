package dev.drimtim.smpinvites.invite;

/**
 * Outcome of an invite operation.
 *
 * @param remaining invites the affected member has left, 0 when it does not apply
 */
public record InviteResult(Status status, int remaining) {

    public enum Status {
        SUCCESS,
        INVALID_NAME,
        ALREADY_MEMBER,
        ALREADY_JOINED,
        NOT_FOUND,
        NOT_A_MEMBER,
        NO_INVITES_LEFT
    }

    static InviteResult success(int remaining) {
        return new InviteResult(Status.SUCCESS, remaining);
    }

    static InviteResult failure(Status status) {
        return new InviteResult(status, 0);
    }
}
