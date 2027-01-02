package dev.drimtim.smppets.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.drimtim.smppets.fragment.Cost;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PetRepositoryTest {

    private static final UUID STEVE = UUID.randomUUID();
    private static final Cost THIRTY_FIRE = new Cost(Map.of("fire", 30));

    @TempDir
    private Path folder;

    private PetRepository repository;

    @BeforeEach
    void open() {
        repository = PetRepository.open(folder.resolve("pets.db"), Clock.systemUTC());
        repository.join(STEVE, "Steve");
    }

    @AfterEach
    void close() {
        repository.close();
    }

    @Test
    void newPlayersHaveNothing() {
        OwnerData data = repository.join(STEVE, "Steve");
        assertTrue(data.fragments().isEmpty());
        assertTrue(data.pets().isEmpty());
        assertNull(data.active());
    }

    @Test
    void unlockingSpendsTheFragments() {
        repository.addFragments(STEVE, "fire", 45, "test");
        Outcome outcome = repository.unlock(STEVE, "fire_elemental", THIRTY_FIRE);
        assertEquals(Outcome.Status.SUCCESS, outcome.status());
        assertEquals(15, outcome.data().fragments("fire"));
        assertEquals(1, outcome.data().pets().get("fire_elemental").level());
    }

    @Test
    void unlockingTwiceChargesOnce() {
        repository.addFragments(STEVE, "fire", 90, "test");
        repository.unlock(STEVE, "fire_elemental", THIRTY_FIRE);
        Outcome again = repository.unlock(STEVE, "fire_elemental", THIRTY_FIRE);
        assertEquals(Outcome.Status.OUTDATED, again.status());
        assertEquals(60, again.data().fragments("fire"));
    }

    @Test
    void nothingIsSpentIfOneTypeIsMissing() {
        repository.addFragments(STEVE, "fire", 50, "test");
        repository.addFragments(STEVE, "ice", 4, "test");
        Outcome outcome = repository.unlock(STEVE, "steam", new Cost(Map.of("fire", 10, "ice", 5)));
        assertEquals(Outcome.Status.NOT_ENOUGH_FRAGMENTS, outcome.status());
        assertEquals(50, outcome.data().fragments("fire"));
        assertEquals(4, outcome.data().fragments("ice"));
        assertFalse(outcome.data().pets().containsKey("steam"));
    }

    @Test
    void levelsGoUpOneAtATime() {
        repository.grant(STEVE, "duck");
        repository.addFragments(STEVE, "duck", 30, "test");
        Cost ten = new Cost(Map.of("duck", 10));
        assertEquals(Outcome.Status.SUCCESS, repository.levelUp(STEVE, "duck", 1, ten).status());
        Outcome doubleClick = repository.levelUp(STEVE, "duck", 1, ten);
        assertEquals(Outcome.Status.OUTDATED, doubleClick.status());
        assertEquals(2, doubleClick.data().pets().get("duck").level());
        assertEquals(20, doubleClick.data().fragments("duck"));
    }

    @Test
    void skinsAreBoughtOnceAndPutOn() {
        repository.grant(STEVE, "duck");
        repository.addFragments(STEVE, "duck", 25, "test");
        Cost ten = new Cost(Map.of("duck", 10));
        OwnedPet duck = repository.unlockSkin(STEVE, "duck", "pirate", ten).data().pets().get("duck");
        assertEquals("pirate", duck.skin());
        assertEquals(Set.of("pirate"), duck.skins());
        assertEquals(Outcome.Status.OUTDATED, repository.unlockSkin(STEVE, "duck", "pirate", ten).status());

        duck = repository.selectSkin(STEVE, "duck", null).pets().get("duck");
        assertNull(duck.skin());
        assertEquals(Set.of("pirate"), duck.skins());
    }

    @Test
    void skinsNeedThePet() {
        repository.addFragments(STEVE, "duck", 25, "test");
        Outcome outcome = repository.unlockSkin(STEVE, "duck", "pirate", new Cost(Map.of("duck", 10)));
        assertEquals(Outcome.Status.OUTDATED, outcome.status());
        assertEquals(25, outcome.data().fragments("duck"));
    }

    @Test
    void balancesStayWithinLimits() {
        assertEquals(0, repository.addFragments(STEVE, "fire", -5, "test").fragments("fire"));
        repository.setFragments(STEVE, "fire", PetRepository.MAX_FRAGMENTS, "test");
        OwnerData data = repository.addFragments(STEVE, "fire", Integer.MAX_VALUE, "test");
        assertEquals(PetRepository.MAX_FRAGMENTS, data.fragments("fire"));
    }

    @Test
    void revokingPutsThePetAwayAndForgetsItsSkins() {
        repository.grant(STEVE, "duck");
        repository.unlockSkin(STEVE, "duck", "pirate", Cost.FREE);
        repository.setActive(STEVE, "duck");
        OwnerData data = repository.revoke(STEVE, "duck");
        assertNull(data.active());
        assertTrue(data.pets().isEmpty());
        assertEquals(Set.of(), repository.grant(STEVE, "duck").pets().get("duck").skins());
    }

    @Test
    void everythingSurvivesARestart() {
        repository.grant(STEVE, "duck");
        repository.rename(STEVE, "duck", "<red>Donald");
        repository.setLevel(STEVE, "duck", 3);
        repository.setActive(STEVE, "duck");
        repository.addFragments(STEVE, "fire", 7, "test");
        OwnerData before = repository.join(STEVE, "Steve");
        repository.close();
        repository = PetRepository.open(folder.resolve("pets.db"), Clock.systemUTC());
        assertEquals(before, repository.join(STEVE, "Steve"));
    }

    @Test
    void findsPeopleIgnoringCaseAndFollowsRenames() {
        assertEquals(STEVE, repository.findByName("sTEVE").orElseThrow().id());
        repository.join(STEVE, "Stephen");
        assertTrue(repository.findByName("Steve").isEmpty());
        assertEquals(STEVE, repository.findByName("stephen").orElseThrow().id());
    }

    @Test
    void failsForStrangersWithoutLeavingAnything() {
        UUID stranger = UUID.randomUUID();
        assertThrows(StorageException.class, () -> repository.addFragments(stranger, "fire", 5, "test"));
        assertEquals(0, repository.join(stranger, "Alex").fragments("fire"));
    }

    @Test
    void borrowedPetsCanBeUnlockedAndKeepTheirLevel() {
        repository.borrow(STEVE, "duck");
        repository.setLevel(STEVE, "duck", 4);
        assertTrue(repository.borrow(STEVE, "duck").pets().get("duck").borrowed());
        Outcome outcome = repository.unlock(STEVE, "duck", Cost.FREE);
        assertEquals(Outcome.Status.SUCCESS, outcome.status());
        assertFalse(outcome.data().pets().get("duck").borrowed());
        assertEquals(4, outcome.data().pets().get("duck").level());
        assertFalse(repository.borrow(STEVE, "duck").pets().get("duck").borrowed());
    }

    @Test
    void oldDatabasesAreUpdated() throws SQLException {
        repository.grant(STEVE, "duck");
        repository.close();
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + folder.resolve("pets.db"));
                Statement statement = connection.createStatement()) {
            statement.execute("ALTER TABLE pets DROP COLUMN borrowed");
            statement.execute("PRAGMA user_version = 1");
        }
        repository = PetRepository.open(folder.resolve("pets.db"), Clock.systemUTC());
        assertFalse(repository.join(STEVE, "Steve").pets().get("duck").borrowed());
    }

    @Test
    void recordsEveryMovement() throws SQLException {
        repository.addFragments(STEVE, "fire", 40, "redeem");
        repository.addFragments(STEVE, "fire", 0, "nothing");
        repository.unlock(STEVE, "fire_elemental", THIRTY_FIRE);
        List<String> movements = new ArrayList<>();
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + folder.resolve("pets.db"));
                Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SELECT change, amount, reason FROM movements ORDER BY id")) {
            while (rows.next()) {
                movements.add(rows.getInt(1) + " " + rows.getInt(2) + " " + rows.getString(3));
            }
        }
        assertEquals(List.of("40 40 redeem", "-30 10 unlock fire_elemental"), movements);
    }
}
