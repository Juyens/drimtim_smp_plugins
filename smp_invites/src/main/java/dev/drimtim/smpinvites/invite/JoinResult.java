package dev.drimtim.smpinvites.invite;

import org.jspecify.annotations.Nullable;

/**
 * Outcome of recording a join.
 *
 * @param inviterKey who to notify, only present when an invite was just used
 */
public record JoinResult(AccessDecision access, @Nullable String inviterKey) {
}
