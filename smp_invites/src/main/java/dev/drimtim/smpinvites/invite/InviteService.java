package dev.drimtim.smpinvites.invite;

import dev.drimtim.smpinvites.config.Settings;
import dev.drimtim.smpinvites.invite.InviteResult.Status;
import dev.drimtim.smpinvites.storage.MemberRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The invite rules.
 *
 * <p>An invite is reserved when it is sent, becomes permanent when the invitee first
 * joins, and goes back to its owner if it is cancelled before that.
 *
 * <p>Not thread-safe: every call must run on the database thread. That is also what
 * keeps check-then-write sequences, such as spending the last invite, free of races.
 */
public final class InviteService {

    private final MemberRepository members;
    private final Supplier<Settings> settings;
    private final Clock clock;

    public InviteService(MemberRepository members, Supplier<Settings> settings, Clock clock) {
        this.members = members;
        this.settings = settings;
        this.clock = clock;
    }

    public InviteResult invite(String inviterName, String inviteeName) {
        if (!isValidName(inviteeName)) {
            return InviteResult.failure(Status.INVALID_NAME);
        }
        Member inviter = members.find(Member.keyOf(inviterName)).orElse(null);
        if (inviter == null) {
            return InviteResult.failure(Status.NOT_A_MEMBER);
        }
        if (members.find(Member.keyOf(inviteeName)).isPresent()) {
            return InviteResult.failure(Status.ALREADY_MEMBER);
        }
        int remaining = allowanceOf(inviter).remaining();
        if (remaining == 0) {
            return InviteResult.failure(Status.NO_INVITES_LEFT);
        }
        members.insert(Member.pending(inviteeName, inviter.key(), now()));
        return InviteResult.success(remaining - 1);
    }

    public InviteResult cancel(String inviterName, String inviteeName) {
        String inviterKey = Member.keyOf(inviterName);
        Member invitee = members.find(Member.keyOf(inviteeName)).orElse(null);
        if (invitee == null || !inviterKey.equals(invitee.inviterKey())) {
            return InviteResult.failure(Status.NOT_FOUND);
        }
        if (invitee.hasJoined()) {
            return InviteResult.failure(Status.ALREADY_JOINED);
        }
        members.delete(invitee.key());
        return InviteResult.success(remainingOf(inviterKey));
    }

    public Optional<InviteSummary> summaryOf(String name) {
        return members.find(Member.keyOf(name)).map(member -> {
            List<Member> invitees = members.findInvitees(member.key());
            return new InviteSummary(
                    Allowance.of(member, invitees.size(), settings.get().invites().defaultAmount()),
                    invitees.stream().filter(invitee -> !invitee.hasJoined()).toList(),
                    invitees.stream().filter(Member::hasJoined).toList());
        });
    }

    /** Lets someone in without spending anyone's invites. */
    public InviteResult add(String name) {
        if (!isValidName(name)) {
            return InviteResult.failure(Status.INVALID_NAME);
        }
        if (members.find(Member.keyOf(name)).isPresent()) {
            return InviteResult.failure(Status.ALREADY_MEMBER);
        }
        members.insert(Member.pending(name, null, now()));
        return InviteResult.success(0);
    }

    /**
     * Revokes someone's access. The people they invited keep theirs. The inviter gets
     * the invite back if it was still pending, or always if the config says so.
     */
    public InviteResult remove(String name) {
        Member member = members.find(Member.keyOf(name)).orElse(null);
        if (member == null) {
            return InviteResult.failure(Status.NOT_FOUND);
        }
        String inviterKey = member.inviterKey();
        boolean forfeits = member.hasJoined() && !settings.get().invites().refundOnRemove();
        members.inTransaction(() -> {
            if (inviterKey != null && forfeits) {
                members.addForfeitedInvite(inviterKey);
            }
            members.delete(member.key());
        });
        return InviteResult.success(0);
    }

    public InviteResult give(String name, int amount) {
        if (amount < 1) {
            throw new IllegalArgumentException("Amount must be positive: " + amount);
        }
        String key = Member.keyOf(name);
        if (!members.addExtraInvites(key, amount)) {
            return InviteResult.failure(Status.NOT_FOUND);
        }
        return InviteResult.success(remainingOf(key));
    }

    public AccessDecision checkAccess(String name) {
        return members.find(Member.keyOf(name))
                .map(member -> checkAccess(member, name))
                .orElse(AccessDecision.NOT_INVITED);
    }

    /**
     * Records that a player is in, which is what makes an invite permanent.
     *
     * @param openAccess whether the player may be here without an invite, in which case
     *         they are registered so they can invite others
     */
    public JoinResult recordJoin(String name, boolean openAccess) {
        Member member = members.find(Member.keyOf(name)).orElse(null);
        if (member == null) {
            if (!openAccess) {
                return new JoinResult(AccessDecision.NOT_INVITED, null);
            }
            members.insert(Member.joined(name, now()));
            return new JoinResult(AccessDecision.ALLOWED, null);
        }
        if (!member.hasJoined()) {
            members.markJoined(member.key(), name, now());
            return new JoinResult(AccessDecision.ALLOWED, member.inviterKey());
        }
        return new JoinResult(openAccess ? AccessDecision.ALLOWED : checkAccess(member, name), null);
    }

    public List<Member> allMembers() {
        return members.findAll();
    }

    public List<String> namesStartingWith(String prefix, int limit) {
        return members.findNamesStartingWith(Member.keyOf(prefix), limit);
    }

    public List<String> pendingInviteesOf(String name) {
        return members.findInvitees(Member.keyOf(name)).stream()
                .filter(invitee -> !invitee.hasJoined())
                .map(Member::name)
                .toList();
    }

    private AccessDecision checkAccess(Member member, String name) {
        // An invite may be typed in any case, so the spelling only counts once claimed.
        boolean wrongCase = member.hasJoined() && !member.name().equals(name);
        return wrongCase && settings.get().access().exactNameCase()
                ? AccessDecision.wrongCase(member.name())
                : AccessDecision.ALLOWED;
    }

    private boolean isValidName(String name) {
        return settings.get().invites().namePattern().matcher(name).matches();
    }

    private Allowance allowanceOf(Member member) {
        return Allowance.of(
                member, members.countInvitees(member.key()), settings.get().invites().defaultAmount());
    }

    private int remainingOf(String key) {
        return members.find(key).map(member -> allowanceOf(member).remaining()).orElse(0);
    }

    private Instant now() {
        return clock.instant();
    }
}
