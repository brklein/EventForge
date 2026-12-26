package eventforge.dao;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.sqlite.SQLiteConfig;

/**
 * Opens connections to the SQLite file, creates the schema on first run and supplies the transaction helper
 * (Design §2.2, §5.2). Each service receives one through its constructor, so every test can point it at its
 * own temporary database (Design §4.2, constructor injection).
 */
public class DatabaseManager {
    /** Location of the schema script on the classpath (src/main/resources/db/schema.sql). */
    public static final String SCHEMA_RESOURCE = "/db/schema.sql";
    /** Demonstration data loaded into an empty database (src/main/resources/db/seed.sql). */
    public static final String SEED_RESOURCE = "/db/seed.sql";
    /** How long, in milliseconds, a second writer waits for the database lock before failing. */
    public static final int BUSY_TIMEOUT_MS = 5000;

    private final String jdbcUrl;      // for example jdbc:sqlite:eventforge.db

    /** Creates a manager for the database at the given JDBC URL. Does not open a connection yet. */
    public DatabaseManager(String jdbcUrl) {
        this.jdbcUrl = jdbcUrl;
    }

    public String getJdbcUrl() { return jdbcUrl; }

    /**
     * Opens a new connection with the settings every use case relies on:
     * PRAGMA foreign_keys = ON, PRAGMA synchronous = FULL, the busy timeout, and auto-commit off (NFR-3).
     */
    public Connection openConnection() {
        return open(SQLiteConfig.TransactionMode.DEFERRED);
    }

    /** Runs schema.sql if the tables do not exist yet. Safe to call on every start (CREATE ... IF NOT EXISTS). */
    public void createSchema() {
        List<String> statements = splitStatements(readResource(SCHEMA_RESOURCE));
        inTransaction(connection -> {
            try (Statement statement = connection.createStatement()) {
                for (String sql : statements) {
                    statement.execute(sql);
                }
            }
            return null;
        });
    }

    /**
     * Loads the demonstration data in seed.sql when the conventions table is empty, so a new install opens
     * with one convention, two staff accounts, rooms and events. Does nothing on later starts.
     */
    public void loadSeedDataIfEmpty() {
        inTransaction(connection -> {
            try (Statement statement = connection.createStatement();
                 var rows = statement.executeQuery("SELECT COUNT(*) FROM conventions")) {
                if (rows.next() && rows.getInt(1) > 0) {
                    return null;
                }
            }
            try (Statement statement = connection.createStatement()) {
                for (String sql : splitStatements(readResource(SEED_RESOURCE))) {
                    statement.execute(sql);
                }
            }
            return null;
        });
    }

    /**
     * Runs work in one transaction: commits once at the end, or rolls back on any exception (NFR-3).
     * Runtime exceptions from work are rethrown unchanged; SQLExceptions are rethrown wrapped in an unchecked
     * exception. The services turn trigger aborts into BusinessRuleException.
     */
    public <T> T inTransaction(TransactionWork<T> work) {
        return run(SQLiteConfig.TransactionMode.DEFERRED, work);
    }

    /**
     * Same as inTransaction, but starts with BEGIN IMMEDIATE so the write lock is taken before the first read.
     * Used by event registration so the seat-count check and the insert are one atomic step (UC-5, Design §6.1).
     */
    public <T> T inImmediateTransaction(TransactionWork<T> work) {
        return run(SQLiteConfig.TransactionMode.IMMEDIATE, work);
    }

    /** Opens a connection, runs work, then commits; on any exception rolls back and rethrows. Always closes. */
    private <T> T run(SQLiteConfig.TransactionMode mode, TransactionWork<T> work) {
        try (Connection connection = open(mode)) {
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException e) {
                rollbackQuietly(connection);
                throw new DataAccessException("Database operation failed", e);
            } catch (RuntimeException | Error e) {
                rollbackQuietly(connection);
                throw e;
            }
        } catch (SQLException e) {                   // opening or closing the connection failed
            throw new DataAccessException("Could not use the database at " + jdbcUrl, e);
        }
    }

    /**
     * Opens a connection with the NFR-3/NFR-4 settings. The settings are passed to the driver when the connection
     * opens, because SQLite ignores PRAGMA foreign_keys inside a transaction. With auto-commit off, the driver
     * starts each transaction with BEGIN DEFERRED or BEGIN IMMEDIATE, as chosen by mode.
     */
    private Connection open(SQLiteConfig.TransactionMode mode) {
        SQLiteConfig config = new SQLiteConfig();
        config.enforceForeignKeys(true);
        config.setSynchronous(SQLiteConfig.SynchronousMode.FULL);
        config.setBusyTimeout(BUSY_TIMEOUT_MS);
        config.setTransactionMode(mode);
        try {
            Connection connection = DriverManager.getConnection(jdbcUrl, config.toProperties());
            connection.setAutoCommit(false);
            return connection;
        } catch (SQLException e) {
            throw new DataAccessException("Could not open the database at " + jdbcUrl, e);
        }
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // The original exception matters more; SQLite rolls back anyway when the connection closes.
        }
    }

    /** Reads a text file from the classpath. */
    private static String readResource(String resource) {
        try (InputStream in = DatabaseManager.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Missing resource: " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Splits a SQL script into statements. A statement ends with ';' at the end of a line, except inside a
     * CREATE TRIGGER block, which ends at its "END;" line (the trigger body contains its own ';').
     * Lines starting with "--" are comments and are skipped.
     */
    static List<String> splitStatements(String script) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inTrigger = false;
        for (String line : script.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("--")) {
                continue;
            }
            current.append(line).append('\n');
            if (trimmed.toUpperCase().startsWith("CREATE TRIGGER")) {
                inTrigger = true;
            }
            boolean ends = inTrigger ? trimmed.equalsIgnoreCase("END;") : trimmed.endsWith(";");
            if (ends) {
                statements.add(current.toString());
                current.setLength(0);
                inTrigger = false;
            }
        }
        if (!current.toString().isBlank()) {
            statements.add(current.toString());
        }
        return statements;
    }
}
