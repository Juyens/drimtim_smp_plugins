package dev.drimtim.smpinvites.invite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.drimtim.smpinvites.TestConfig;
import dev.drimtim.smpinvites.config.Settings;
import dev.drimtim.smpinvites.invite.InviteResult.Status;
import dev.drimtim.smpinvites.storage.MemberRepository;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class InviteServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-22T20:00:00Z");

    @TempDir
    private Path directory;

    private MemberRepository members;
    private Settings settings = TestConfig.settings();
    private InviteService invites;

    @BeforeEach
    void setUp() {
        members = MemberRepository.open(directory.resolve("invites.db"));
        invites = new InviteService(members, () -> settings, Clock.fixed(NOW, ZoneOffset.UTC));
        invites.recordJoin("Juyens", true);
    }

    @AfterEach
    void tearDown() {
        members.close();
    }

    @Test
    void anInviteLetsTheInviteeInAndIsReserved() {
        assertEquals(new InviteResult(Status.SUCCESS, 2), invites.invite("Juyens", "Juan"));
        assertTrue(invites.checkAccess("Juan").isAllowed());
        assertEquals(AccessDecision.NOT_INVITED, invites.checkAccess("Pedro"));
    }

    @Test
    void invitesRunOut() {
        for (String name : List.of("Juan", "Ana", "Luis")) {
            assertEquals(Status.SUCCESS, invites.invite("Juyens", name).status());
        }
        assertEquals(Status.NO_INVITES_LEFT, invites.invite("Juyens", "Pedro").status());
        assertEquals(AccessDecision.NOT_INVITED, invites.checkAccess("Pedro"));
    }

    @Test
    void aPendingInviteCanBeCancelledAndComesBack() {
        invites.invite("Juyens", "Juan");
        assertEquals(new InviteResult(Status.SUCCESS, 3), invites.cancel("Juyens", "juan"));
        assertEquals(AccessDecision.NOT_INVITED, invites.checkAccess("Juan"));
    }

    @Test
    void anInviteIsPermanentOnceUsed() {
        invites.invite("Juyens", "Juan");
        JoinResult result = invites.recordJoin("Juan", false);
        assertTrue(result.access().isAllowed());
        assertEquals("juyens", result.inviterKey());
        assertEquals(Status.ALREADY_JOINED, invites.cancel("Juyens", "Juan").status());
        assertEquals(2, invites.summaryOf("Juyens").orElseThrow().allowance().remaining());
    }

    @Test
    void onlyTheFirstJoinReportsTheInviter() {
        invites.invite("Juyens", "Juan");
        invites.recordJoin("Juan", false);
        assertNull(invites.recordJoin("Juan", false).inviterKey());
    }

    @Test
    void nobodyCanCancelSomeoneElsesInvite() {
        invites.recordJoin("Ana", true);
        invites.invite("Juyens", "Juan");
        assertEquals(Status.NOT_FOUND, invites.cancel("Ana", "Juan").status());
        assertTrue(invites.checkAccess("Juan").isAllowed());
    }

    @Test
    void existingMembersCantBeInvitedAgainInAnyCase() {
        invites.invite("Juyens", "Juan");
        assertEquals(Status.ALREADY_MEMBER, invites.invite("Juyens", "JUAN").status());
        assertEquals(Status.ALREADY_MEMBER, invites.invite("Juyens", "Juyens").status());
    }

    @Test
    void outsidersCantInvite() {
        assertEquals(Status.NOT_A_MEMBER, invites.invite("Stranger", "Juan").status());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ab", "seventeen_letters", "has space", "ñandu", "<red>x", "a'; DROP TABLE members;--"})
    void invalidNamesAreRejected(String name) {
        assertEquals(Status.INVALID_NAME, invites.invite("Juyens", name).status());
        assertEquals(Status.INVALID_NAME, invites.add(name).status());
    }

    @Test
    void theInviteCanBeTypedInAnyCaseButTheClaimedNameIsExact() {
        invites.invite("Juyens", "juan");
        assertTrue(invites.checkAccess("Juan").isAllowed());
        invites.recordJoin("Juan", false);
        assertEquals(AccessDecision.wrongCase("Juan"), invites.checkAccess("JUAN"));
        assertEquals(AccessDecision.wrongCase("Juan"), invites.recordJoin("JUAN", false).access());
    }

    @Test
    void exactCaseCanBeTurnedOff() {
        settings = TestConfig.settings("access.exact-name-case", false);
        assertTrue(invites.checkAccess("JUYENS").isAllowed());
    }

    @Test
    void joiningAfterBeingCancelledIsDenied() {
        invites.invite("Juyens", "Juan");
        invites.cancel("Juyens", "Juan");
        assertEquals(AccessDecision.NOT_INVITED, invites.recordJoin("Juan", false).access());
        assertEquals(AccessDecision.NOT_INVITED, invites.checkAccess("Juan"));
    }

    @Test
    void removingAPendingMemberRefundsTheInvite() {
        invites.invite("Juyens", "Juan");
        invites.remove("Juan");
        assertEquals(3, invites.summaryOf("Juyens").orElseThrow().allowance().remaining());
    }

    @Test
    void removingAJoinedMemberRefundsOnlyIfConfigured() {
        invites.invite("Juyens", "Juan");
        invites.recordJoin("Juan", false);
        invites.remove("Juan");
        assertEquals(AccessDecision.NOT_INVITED, invites.checkAccess("Juan"));
        assertEquals(2, invites.summaryOf("Juyens").orElseThrow().allowance().remaining());

        settings = TestConfig.settings("invites.refund-on-remove", true);
        invites.invite("Juyens", "Ana");
        invites.recordJoin("Ana", false);
        invites.remove("Ana");
        assertEquals(2, invites.summaryOf("Juyens").orElseThrow().allowance().remaining());
    }

    @Test
    void removingSomeoneKeepsTheirInvitees() {
        invites.invite("Juyens", "Juan");
        invites.recordJoin("Juan", false);
        invites.invite("Juan", "Pedro");
        invites.remove("Juan");
        assertTrue(invites.checkAccess("Pedro").isAllowed());
        assertNull(members.find("pedro").orElseThrow().inviterKey());
    }

    @Test
    void grantedInvitesAddToTheDefault() {
        assertEquals(new InviteResult(Status.SUCCESS, 8), invites.give("juyens", 5));
        assertEquals(Status.NOT_FOUND, invites.give("Stranger", 5).status());
    }

    @Test
    void repeatedGrantsDontOverflow() {
        for (int i = 0; i < 3; i++) {
            invites.give("Juyens", Integer.MAX_VALUE);
        }
        assertEquals(1_000_003, invites.summaryOf("Juyens").orElseThrow().allowance().remaining());
    }

    @Test
    void loweringTheDefaultNeverGoesNegative() {
        invites.invite("Juyens", "Juan");
        invites.invite("Juyens", "Ana");
        settings = TestConfig.settings("invites.default-amount", 1);
        assertEquals(0, invites.summaryOf("Juyens").orElseThrow().allowance().remaining());
        assertEquals(Status.NO_INVITES_LEFT, invites.invite("Juyens", "Luis").status());
    }

    @Test
    void staffAdditionsAreFree() {
        assertEquals(Status.SUCCESS, invites.add("Ana").status());
        assertTrue(invites.checkAccess("Ana").isAllowed());
        assertNull(members.find("ana").orElseThrow().inviterKey());
    }

    @Test
    void suggestionsTreatWildcardsLiterally() {
        invites.add("a_b");
        invites.add("axb");
        assertEquals(List.of("a_b"), invites.namesStartingWith("A_", 10));
        assertEquals(List.of(), invites.namesStartingWith("%", 10));
    }
}
