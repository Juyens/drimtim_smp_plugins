package dev.drimtim.smpinvites.invite;

import java.util.List;

/** What a player sees about their own invites. */
public record InviteSummary(Allowance allowance, List<Member> pending, List<Member> joined) {
}
