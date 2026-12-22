package dev.drimtim.smpinvites.storage;

import dev.drimtim.smpinvites.invite.Member;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Members stored in SQLite.
 *
 * <p>Holds a single connection and is not thread-safe, see {@link DatabaseExecutor}.
 * Values always travel as statement parameters, never as part of the SQL text.
 */
public final class MemberRepository implements AutoCloseable {

    private static final int SCHEMA_VERSION = 1;

    /** Far above any real use, and keeps repeated grants from overflowing. */
    private static final int MAX_EXTRA_INVITES = 1_000_000;

    private static final String COLUMNS =
            "name, inviter_key, invited_at, joined_at, extra_invites, forfeited_invites";

    private final Connection connection;

    private MemberRepository(Connection connection) {
        this.connection = connection;
    }

    public static MemberRepository open(Path file) {
        try {
            Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
            try {
                prepare(connection);
            } catch (SQLException | RuntimeException e) {
                connection.close();
                throw e;
            }
            return new MemberRepository(connection);
        } catch (SQLException e) {
            throw new StorageException("Could not open " + file, e);
        }
    }

    private static void prepare(Connection connection) throws SQLException {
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
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS members (
                        name_key          TEXT    NOT NULL PRIMARY KEY,
                        name              TEXT    NOT NULL,
                        inviter_key       TEXT    REFERENCES members (name_key) ON DELETE SET NULL,
                        invited_at        INTEGER NOT NULL,
                        joined_at         INTEGER,
                        extra_invites     INTEGER NOT NULL DEFAULT 0,
                        forfeited_invites INTEGER NOT NULL DEFAULT 0
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS members_inviter ON members (inviter_key)");
            statement.execute("PRAGMA user_version = " + SCHEMA_VERSION);
        }
    }

    public Optional<Member> find(String key) {
        return query("SELECT " + COLUMNS + " FROM members WHERE name_key = ?", key).stream().findFirst();
    }

    public List<Member> findInvitees(String inviterKey) {
        return query(
                "SELECT " + COLUMNS + " FROM members WHERE inviter_key = ? ORDER BY invited_at, name_key",
                inviterKey);
    }

    public List<Member> findAll() {
        return query("SELECT " + COLUMNS + " FROM members ORDER BY invited_at, name_key");
    }

    public List<String> findNamesStartingWith(String keyPrefix, int limit) {
        return query(
                        "SELECT " + COLUMNS + " FROM members WHERE substr(name_key, 1, ?) = ?"
                                + " ORDER BY name_key LIMIT ?",
                        keyPrefix.length(), keyPrefix, limit)
                .stream()
                .map(Member::name)
                .toList();
    }

    public int countInvitees(String inviterKey) {
        try (PreparedStatement statement =
                        prepare("SELECT COUNT(*) FROM members WHERE inviter_key = ?", inviterKey);
                ResultSet result = statement.executeQuery()) {
            return result.next() ? result.getInt(1) : 0;
        } catch (SQLException e) {
            throw new StorageException("Could not count invitees", e);
        }
    }

    public void insert(Member member) {
        Instant joinedAt = member.joinedAt();
        update(
                "INSERT INTO members (name_key, " + COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?)",
                member.key(),
                member.name(),
                member.inviterKey(),
                member.invitedAt().toEpochMilli(),
                joinedAt == null ? null : joinedAt.toEpochMilli(),
                member.extraInvites(),
                member.forfeitedInvites());
    }

    /** Also stores the player's real spelling of their name. */
    public void markJoined(String key, String name, Instant joinedAt) {
        update("UPDATE members SET name = ?, joined_at = ? WHERE name_key = ?",
                name, joinedAt.toEpochMilli(), key);
    }

    /** Returns false if there is no such member. */
    public boolean addExtraInvites(String key, int amount) {
        return update("UPDATE members SET extra_invites = MIN(extra_invites + ?, ?) WHERE name_key = ?",
                amount, MAX_EXTRA_INVITES, key) > 0;
    }

    public void addForfeitedInvite(String key) {
        update("UPDATE members SET forfeited_invites = forfeited_invites + 1 WHERE name_key = ?", key);
    }

    public void delete(String key) {
        update("DELETE FROM members WHERE name_key = ?", key);
    }

    /** Applies every change made by {@code work}, or none of them if it fails. */
    public void inTransaction(Runnable work) {
        try {
            connection.setAutoCommit(false);
            try {
                work.run();
                connection.commit();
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

    @Override
    public void close() {
        try {
            connection.close();
        } catch (SQLException e) {
            throw new StorageException("Could not close the database", e);
        }
    }

    private List<Member> query(String sql, Object... parameters) {
        try (PreparedStatement statement = prepare(sql, parameters);
                ResultSet result = statement.executeQuery()) {
            List<Member> members = new ArrayList<>();
            while (result.next()) {
                members.add(read(result));
            }
            return members;
        } catch (SQLException e) {
            throw new StorageException("Could not read members", e);
        }
    }

    private int update(String sql, @Nullable Object... parameters) {
        try (PreparedStatement statement = prepare(sql, parameters)) {
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw new StorageException("Could not update members", e);
        }
    }

    private PreparedStatement prepare(String sql, @Nullable Object... parameters)
            throws SQLException {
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

    private static Member read(ResultSet row) throws SQLException {
        long joinedAt = row.getLong("joined_at");
        boolean pending = row.wasNull();
        return new Member(
                row.getString("name"),
                row.getString("inviter_key"),
                Instant.ofEpochMilli(row.getLong("invited_at")),
                pending ? null : Instant.ofEpochMilli(joinedAt),
                row.getInt("extra_invites"),
                row.getInt("forfeited_invites"));
    }
}
