package dev.drimtim.smpinvites.tree;

import dev.drimtim.smpinvites.invite.Allowance;
import dev.drimtim.smpinvites.invite.Member;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Who invited whom, flattened into the lines to print. Branches deeper than the
 * requested depth are summed up in {@link Line#hidden()}.
 *
 * @param root member the tree starts at, or null for everyone added without an invite
 * @param inviter who invited the root, if anyone
 * @param total people below the root, including the ones not shown
 */
public record InviteTree(@Nullable Member root, @Nullable Member inviter, int total, List<Line> lines) {

    /**
     * @param guides for each level above this one, whether its branch continues below
     * @param last whether this is the last entry of its branch
     * @param hidden people below this member that are not shown
     */
    public record Line(Member member, Allowance allowance, List<Boolean> guides, boolean last, int hidden) {
    }

    /** Returns empty if there is no member with that key. */
    public static Optional<InviteTree> of(
            Collection<Member> members, String rootKey, int depth, int defaultAmount) {
        Builder builder = new Builder(members, defaultAmount);
        Member root = builder.byKey.get(rootKey);
        if (root == null) {
            return Optional.empty();
        }
        List<Member> children = builder.childrenOf(rootKey);
        builder.append(children, List.of(), depth);
        String inviterKey = root.inviterKey();
        Member inviter = inviterKey == null ? null : builder.byKey.get(inviterKey);
        return Optional.of(new InviteTree(root, inviter, builder.countBelow(rootKey), builder.lines));
    }

    /** Lists everyone who was not invited by a player, which is where each tree starts. */
    public static InviteTree ofRoots(Collection<Member> members, int defaultAmount) {
        Builder builder = new Builder(members, defaultAmount);
        List<Member> roots = members.stream().filter(member -> member.inviterKey() == null).toList();
        builder.append(roots, List.of(), 1);
        return new InviteTree(null, null, members.size(), builder.lines);
    }

    private static final class Builder {

        private final Map<String, Member> byKey = new HashMap<>();
        private final Map<String, List<Member>> children = new HashMap<>();
        private final List<Line> lines = new ArrayList<>();
        private final int defaultAmount;

        Builder(Collection<Member> members, int defaultAmount) {
            this.defaultAmount = defaultAmount;
            for (Member member : members) {
                byKey.put(member.key(), member);
                String inviterKey = member.inviterKey();
                if (inviterKey != null) {
                    children.computeIfAbsent(inviterKey, key -> new ArrayList<>()).add(member);
                }
            }
        }

        List<Member> childrenOf(String key) {
            return children.getOrDefault(key, List.of());
        }

        void append(List<Member> siblings, List<Boolean> guides, int depth) {
            for (int i = 0; i < siblings.size(); i++) {
                Member member = siblings.get(i);
                List<Member> invitees = childrenOf(member.key());
                boolean last = i == siblings.size() - 1;
                boolean expanded = depth > 1;
                Allowance allowance = Allowance.of(member, invitees.size(), defaultAmount);
                lines.add(new Line(member, allowance, guides, last, expanded ? 0 : countBelow(member.key())));
                if (expanded) {
                    List<Boolean> childGuides = new ArrayList<>(guides);
                    childGuides.add(!last);
                    append(invitees, List.copyOf(childGuides), depth - 1);
                }
            }
        }

        /** Iterative, since a chain of single invites can be as long as the member list. */
        int countBelow(String key) {
            Set<String> seen = new HashSet<>();
            Deque<String> pending = new ArrayDeque<>();
            pending.add(key);
            seen.add(key);
            while (!pending.isEmpty()) {
                for (Member child : childrenOf(pending.remove())) {
                    if (seen.add(child.key())) {
                        pending.add(child.key());
                    }
                }
            }
            return seen.size() - 1;
        }
    }
}
