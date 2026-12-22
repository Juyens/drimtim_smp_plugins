package dev.drimtim.smpinvites.invite;

/**
 * How many invites a member has spent or reserved, out of how many they own.
 */
public record Allowance(int used, int limit) {

    public static Allowance of(Member member, int invitees, int defaultAmount) {
        return new Allowance(invitees + member.forfeitedInvites(), defaultAmount + member.extraInvites());
    }

    /** Never negative, even if the default was lowered below what is already used. */
    public int remaining() {
        return Math.max(0, limit - used);
    }
}
