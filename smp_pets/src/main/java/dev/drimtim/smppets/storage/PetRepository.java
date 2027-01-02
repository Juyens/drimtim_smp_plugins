package dev.drimtim.smppets.storage;

import dev.drimtim.smppets.fragment.Cost;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Pets and fragments stored in SQLite.
 *
 * <p>Holds a single connection and is not thread-safe, see {@link DatabaseExecutor}. Every
 * change is a transaction that also returns the player's data after it, so spending
 * fragments and receiving something for them always happen together.
 */
public final class PetRepository implements AutoCloseable {

    private static final int SCHEMA_VERSION = 2;

    /** Far above any real use, and keeps repeated grants from overflowing. */
    public static final int MAX_FRAGMENTS = 1_000_000_000;

    private final Connection connection;
    private final Clock clock;

    private PetRepository(Connection connection, Clock clock) {
        this.connection = connection;
        this.clock = clock;
    }

    public static PetRepository open(Path file, Clock clock) {
        try {
            Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
            try {
                prepareSchema(connection);
            } catch (SQLException | RuntimeException e) {
                connection.close();
                throw e;
            }
            return new PetRepository(connection, clock);
        } catch (SQLException e) {
            throw new StorageException("Could not open " + file, e);
        }
    }

    private static void prepareSchema(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA journal_mode = WAL");
            statement.execute("PRAGMA busy_timeout = 3000");

            int version;
            try (ResultSet result = statement.executeQuery("PRAGMA user_version")) {
                version = result.next() ? result.getInt(1) : 0;
            }
            if (version > SCHEMA_VERSION) {
                throw new StorageException("The database was created by a newer version of the plugin");
            }
            if (version == SCHEMA_VERSION) {
                return;
            }
            if (version == 1) {
                statement.execute("ALTER TABLE pets ADD COLUMN borrowed INTEGER NOT NULL DEFAULT 0");
                statement.execute("PRAGMA user_version = " + SCHEMA_VERSION);
                return;
            }
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS players (
                        id     TEXT NOT NULL PRIMARY KEY,
                        name   TEXT NOT NULL,
                        active TEXT
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS players_name ON players (name COLLATE NOCASE)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS fragments (
                        player TEXT    NOT NULL REFERENCES players (id) ON DELETE CASCADE,
                        type   TEXT    NOT NULL,
                        amount INTEGER NOT NULL CHECK (amount >= 0),
                        PRIMARY KEY (player, type)
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS pets (
                        player      TEXT    NOT NULL REFERENCES players (id) ON DELETE CASCADE,
                        pet         TEXT    NOT NULL,
                        level       INTEGER NOT NULL DEFAULT 1,
                        skin        TEXT,
                        name        TEXT,
                        unlocked_at INTEGER NOT NULL,
                        borrowed    INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY (player, pet)
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS skins (
                        player TEXT NOT NULL,
                        pet    TEXT NOT NULL,
                        skin   TEXT NOT NULL,
                        PRIMARY KEY (player, pet, skin),
                        FOREIGN KEY (player, pet) REFERENCES pets (player, pet) ON DELETE CASCADE
                    )
                    """);
            // Every fragment won or spent, to answer "where did my fragments go?".
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS movements (
                        id     INTEGER PRIMARY KEY,
                        player TEXT    NOT NULL REFERENCES players (id) ON DELETE CASCADE,
                        type   TEXT    NOT NULL,
                        change INTEGER NOT NULL,
                        amount INTEGER NOT NULL,
                        reason TEXT    NOT NULL,
                        at     INTEGER NOT NULL
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS movements_player ON movements (player, at)");
            statement.execute("PRAGMA user_version = " + SCHEMA_VERSION);
        }
    }

    /** Registers the player if needed and keeps their current name. */
    public OwnerData join(UUID id, String name) {
        return transaction(() -> {
            update("INSERT INTO players (id, name) VALUES (?, ?) ON CONFLICT (id) DO UPDATE SET name = excluded.name",
                    id.toString(), name);
            return read(id);
        });
    }

    /** Finds someone who has joined before, ignoring case. */
    public Optional<OwnerData> findByName(String name) {
        List<UUID> ids = query("SELECT id FROM players WHERE name = ? COLLATE NOCASE ORDER BY name = ? DESC LIMIT 1",
                row -> UUID.fromString(row.getString(1)), name, name);
        return ids.stream().findFirst().map(this::read);
    }

    /** Adds fragments, or removes them if {@code change} is negative. Never goes below zero. */
    public OwnerData addFragments(UUID id, String type, int change, String reason) {
        return transaction(() -> {
            move(id, type, (long) balance(id, type) + change, reason);
            return read(id);
        });
    }

    public OwnerData setFragments(UUID id, String type, int amount, String reason) {
        return transaction(() -> {
            move(id, type, amount, reason);
            return read(id);
        });
    }

    public Outcome unlock(UUID id, String pet, Cost cost) {
        return transaction(() -> {
            if (owns(id, pet)) {
                return outcome(Outcome.Status.OUTDATED, id);
            }
            if (!spend(id, cost, "unlock " + pet)) {
                return outcome(Outcome.Status.NOT_ENOUGH_FRAGMENTS, id);
            }
            own(id, pet);
            return outcome(Outcome.Status.SUCCESS, id);
        });
    }

    /** @param from the level the player was looking at, so a double click is charged once */
    public Outcome levelUp(UUID id, String pet, int from, Cost cost) {
        return transaction(() -> {
            Integer level = level(id, pet);
            if (level == null || level != from) {
                return outcome(Outcome.Status.OUTDATED, id);
            }
            if (!spend(id, cost, "level " + (from + 1) + " " + pet)) {
                return outcome(Outcome.Status.NOT_ENOUGH_FRAGMENTS, id);
            }
            update("UPDATE pets SET level = ? WHERE player = ? AND pet = ?", from + 1, id.toString(), pet);
            return outcome(Outcome.Status.SUCCESS, id);
        });
    }

    /** Pays for a skin and puts it on. */
    public Outcome unlockSkin(UUID id, String pet, String skin, Cost cost) {
        return transaction(() -> {
            if (level(id, pet) == null || ownsSkin(id, pet, skin)) {
                return outcome(Outcome.Status.OUTDATED, id);
            }
            if (!spend(id, cost, "skin " + skin + " " + pet)) {
                return outcome(Outcome.Status.NOT_ENOUGH_FRAGMENTS, id);
            }
            update("INSERT INTO skins (player, pet, skin) VALUES (?, ?, ?)", id.toString(), pet, skin);
            update("UPDATE pets SET skin = ? WHERE player = ? AND pet = ?", skin, id.toString(), pet);
            return outcome(Outcome.Status.SUCCESS, id);
        });
    }

    public OwnerData selectSkin(UUID id, String pet, @Nullable String skin) {
        return change(id, "UPDATE pets SET skin = ? WHERE player = ? AND pet = ?", skin, id.toString(), pet);
    }

    public OwnerData rename(UUID id, String pet, @Nullable String name) {
        return change(id, "UPDATE pets SET name = ? WHERE player = ? AND pet = ?", name, id.toString(), pet);
    }

    public OwnerData setActive(UUID id, @Nullable String pet) {
        return change(id, "UPDATE players SET active = ? WHERE id = ?", pet, id.toString());
    }

    public OwnerData setLevel(UUID id, String pet, int level) {
        return change(id, "UPDATE pets SET level = ? WHERE player = ? AND pet = ?", level, id.toString(), pet);
    }

    /** Gives a pet for free. Does nothing if the player already has it. */
    public OwnerData grant(UUID id, String pet) {
        return transaction(() -> {
            own(id, pet);
            return read(id);
        });
    }

    /** Starts keeping the level and the looks of a pet that comes from a permission. */
    public OwnerData borrow(UUID id, String pet) {
        return transaction(() -> {
            if (level(id, pet) == null) {
                insertPet(id, pet, true);
            }
            return read(id);
        });
    }

    public OwnerData revoke(UUID id, String pet) {
        return transaction(() -> {
            update("DELETE FROM pets WHERE player = ? AND pet = ?", id.toString(), pet);
            update("UPDATE players SET active = NULL WHERE id = ? AND active = ?", id.toString(), pet);
            return read(id);
        });
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (SQLException e) {
            throw new StorageException("Could not close the database", e);
        }
    }

    private OwnerData change(UUID id, String sql, @Nullable Object... parameters) {
        return transaction(() -> {
            update(sql, parameters);
            return read(id);
        });
    }

    private Outcome outcome(Outcome.Status status, UUID id) {
        return new Outcome(status, read(id));
    }

    private OwnerData read(UUID id) {
        String key = id.toString();
        record Profile(String name, @Nullable String active) {
        }
        Profile profile = query("SELECT name, active FROM players WHERE id = ?",
                        row -> new Profile(row.getString(1), row.getString(2)), key)
                .stream()
                .findFirst()
                .orElseThrow(() -> new StorageException("Unknown player " + key));

        Map<String, Integer> fragments = new HashMap<>();
        query("SELECT type, amount FROM fragments WHERE player = ?",
                row -> fragments.put(row.getString(1), row.getInt(2)), key);

        Map<String, Set<String>> skins = new HashMap<>();
        query("SELECT pet, skin FROM skins WHERE player = ?",
                row -> skins.computeIfAbsent(row.getString(1), pet -> new HashSet<>()).add(row.getString(2)), key);

        Map<String, OwnedPet> pets = new LinkedHashMap<>();
        query("SELECT pet, level, skin, name, borrowed FROM pets WHERE player = ? ORDER BY unlocked_at, pet",
                row -> pets.put(row.getString(1), new OwnedPet(
                        row.getString(1),
                        row.getInt(2),
                        row.getString(3),
                        row.getString(4),
                        Set.copyOf(skins.getOrDefault(row.getString(1), Set.of())),
                        row.getInt(5) != 0)), key);
        return new OwnerData(id, profile.name(), Map.copyOf(fragments), pets, profile.active());
    }

    private boolean spend(UUID id, Cost cost, String reason) {
        for (Map.Entry<String, Integer> entry : cost.amounts().entrySet()) {
            if (balance(id, entry.getKey()) < entry.getValue()) {
                return false;
            }
        }
        cost.amounts().forEach((type, amount) -> move(id, type, balance(id, type) - (long) amount, reason));
        return true;
    }

    private void move(UUID id, String type, long target, String reason) {
        int before = balance(id, type);
        int after = (int) Math.clamp(target, 0L, MAX_FRAGMENTS);
        if (before == after) {
            return;
        }
        update("INSERT INTO fragments (player, type, amount) VALUES (?, ?, ?)"
                        + " ON CONFLICT (player, type) DO UPDATE SET amount = excluded.amount",
                id.toString(), type, after);
        update("INSERT INTO movements (player, type, change, amount, reason, at) VALUES (?, ?, ?, ?, ?, ?)",
                id.toString(), type, after - before, after, reason, clock.millis());
    }

    private int balance(UUID id, String type) {
        return query("SELECT amount FROM fragments WHERE player = ? AND type = ?",
                        row -> row.getInt(1), id.toString(), type)
                .stream().findFirst().orElse(0);
    }

    private @Nullable Integer level(UUID id, String pet) {
        return query("SELECT level FROM pets WHERE player = ? AND pet = ?",
                        row -> row.getInt(1), id.toString(), pet)
                .stream().findFirst().orElse(null);
    }

    private boolean ownsSkin(UUID id, String pet, String skin) {
        return !query("SELECT 1 FROM skins WHERE player = ? AND pet = ? AND skin = ?",
                row -> row.getInt(1), id.toString(), pet, skin).isEmpty();
    }

    private boolean owns(UUID id, String pet) {
        return !query("SELECT 1 FROM pets WHERE player = ? AND pet = ? AND borrowed = 0",
                row -> row.getInt(1), id.toString(), pet).isEmpty();
    }

    /** Keeps the level of a borrowed pet when it becomes theirs for good. */
    private void own(UUID id, String pet) {
        if (level(id, pet) == null) {
            insertPet(id, pet, false);
        } else {
            update("UPDATE pets SET borrowed = 0 WHERE player = ? AND pet = ?", id.toString(), pet);
        }
    }

    private void insertPet(UUID id, String pet, boolean borrowed) {
        update("INSERT INTO pets (player, pet, unlocked_at, borrowed) VALUES (?, ?, ?, ?)",
                id.toString(), pet, clock.millis(), borrowed ? 1 : 0);
    }

    private <T> T transaction(Supplier<T> work) {
        try {
            connection.setAutoCommit(false);
            try {
                T result = work.get();
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new StorageException("Transaction failed", e);
        }
    }

    @FunctionalInterface
    private interface RowReader<T> {
        T read(ResultSet row) throws SQLException;
    }

    private <T> List<T> query(String sql, RowReader<T> reader, Object... parameters) {
        try (PreparedStatement statement = statement(sql, parameters);
                ResultSet rows = statement.executeQuery()) {
            List<T> results = new ArrayList<>();
            while (rows.next()) {
                results.add(reader.read(rows));
            }
            return results;
        } catch (SQLException e) {
            throw new StorageException("Could not read from the database", e);
        }
    }

    private void update(String sql, @Nullable Object... parameters) {
        try (PreparedStatement statement = statement(sql, parameters)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new StorageException("Could not write to the database", e);
        }
    }

    private PreparedStatement statement(String sql, @Nullable Object... parameters) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            return statement;
        } catch (SQLException e) {
            statement.close();
            throw e;
        }
    }
}
