package dev.drimtim.smpinvites.tree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.drimtim.smpinvites.invite.Member;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class InviteTreeTest {

    private static final List<Member> MEMBERS = List.of(
            member("Juyens", null),
            member("Juan", "juyens"),
            member("Ana", "juyens"),
            member("Pedro", "juan"),
            member("Marco", "pedro"),
            member("Sofia", "marco"),
            member("Loner", null));

    @Test
    void showsTheRequestedDepthAndCountsTheRest() {
        InviteTree tree = InviteTree.of(MEMBERS, "juyens", 2, 3).orElseThrow();
        assertEquals(5, tree.total());
        assertEquals(List.of("Juan", "Pedro", "Ana"), names(tree));
        assertEquals(List.of(0, 2, 0), tree.lines().stream().map(InviteTree.Line::hidden).toList());
        assertEquals(List.of(true), tree.lines().get(1).guides());
        assertTrue(tree.lines().get(2).last());
    }

    @Test
    void knowsWhoInvitedTheRoot() {
        assertEquals("Juyens", InviteTree.of(MEMBERS, "juan", 2, 3).orElseThrow().inviter().name());
    }

    @Test
    void rootsAreThoseNobodyInvited() {
        InviteTree tree = InviteTree.ofRoots(MEMBERS, 3);
        assertEquals(List.of("Juyens", "Loner"), names(tree));
        assertEquals(5, tree.lines().getFirst().hidden());
    }

    @Test
    void unknownNamesHaveNoTree() {
        assertTrue(InviteTree.of(MEMBERS, "nobody", 2, 3).isEmpty());
    }

    @Test
    void veryLongChainsDontOverflowTheStack() {
        List<Member> chain = new ArrayList<>(List.of(member("p0", null)));
        for (int i = 1; i <= 50_000; i++) {
            chain.add(member("p" + i, "p" + (i - 1)));
        }
        assertEquals(50_000, InviteTree.of(chain, "p0", 2, 3).orElseThrow().total());
    }

    @Test
    void pagesStayInRange() {
        List<Integer> numbers = List.of(1, 2, 3, 4, 5);
        assertEquals(new Page<>(List.of(1, 2), 1, 3), Page.of(numbers, 1, 2));
        assertEquals(new Page<>(List.of(5), 3, 3), Page.of(numbers, Integer.MAX_VALUE, 2));
        assertEquals(new Page<>(List.of(), 1, 1), Page.of(List.of(), 1, 2));
    }

    private static List<String> names(InviteTree tree) {
        return tree.lines().stream().map(line -> line.member().name()).toList();
    }

    private static Member member(String name, String inviterKey) {
        return Member.pending(name, inviterKey, Instant.EPOCH);
    }
}
