package eventforge.dao;

import java.sql.SQLException;

/**
 * Unchecked wrapper for a SQLException from JDBC, so services and lambdas need not declare it.
 * The original SQLException (with SQLite's message, such as a trigger's "Event is full") is the cause.
 */
public class DataAccessException extends RuntimeException {

    public DataAccessException(String message, SQLException cause) {
        super(message + ": " + cause.getMessage(), cause);
    }

    /** The SQLite error message, for example the text of a trigger's RAISE(ABORT, ...). */
    public String getSqliteMessage() {
        return getCause().getMessage();
    }
}
