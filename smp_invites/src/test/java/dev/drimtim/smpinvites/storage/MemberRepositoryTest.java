package dev.drimtim.smpinvites.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.drimtim.smpinvites.invite.Member;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MemberRepositoryTest {

    @TempDir
    private Path directory;

    @Test
    void membersSurviveReopening() {
        Member member = new Member("Juan", null, Instant.ofEpochMilli(1), Instant.ofEpochMilli(2), 4, 5);
        try (MemberRepository members = open()) {
            members.insert(member);
        }
        try (MemberRepository members = open()) {
            assertEquals(member, members.find("juan").orElseThrow());
        }
    }

    @Test
    void aFailedTransactionChangesNothing() {
        try (MemberRepository members = open()) {
            members.insert(Member.pending("Juan", null, Instant.EPOCH));
            assertThrows(IllegalStateException.class, () -> members.inTransaction(() -> {
                members.delete("juan");
                throw new IllegalStateException();
            }));
            assertTrue(members.find("juan").isPresent());
        }
    }

    @Test
    void aDamagedFileIsReported() throws Exception {
        Files.writeString(directory.resolve("invites.db"), "this is not a database, just a long enough text file");
        assertThrows(StorageException.class, this::open);
    }

    private MemberRepository open() {
        return MemberRepository.open(directory.resolve("invites.db"));
    }
}
