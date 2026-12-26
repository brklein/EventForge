package eventforge.service;

import eventforge.dao.DataAccessException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Thrown when valid input breaks a business rule: room too small, schedule overlap, room still in use
 * (UC-3 alt 5a, UC-4 alt 4a/5a). The message is user-readable and is shown in a dialog (NFR-2).
 */
public class BusinessRuleException extends RuntimeException {
    /** SQLite reports a trigger's RAISE(ABORT, 'text') as "... (text)"; this picks out the text. */
    private static final Pattern TRIGGER_TEXT = Pattern.compile("\\(([^()]*)\\)\\s*$");

    /** Creates a rule violation with a message for the user. */
    public BusinessRuleException(String message) {
        super(message);
    }

    /** Creates a rule violation that wraps a lower-level cause, such as a trigger abort from SQLite. */
    public BusinessRuleException(String message, Throwable cause) {
        super(message, cause);
    }

    /**
     * Turns a database error into the exception a controller should show (Design §8.1). A trigger abort, the
     * second safeguard of NFR-4, becomes a BusinessRuleException carrying the trigger's message, such as
     * "Event is full". Any other database error is returned unchanged, so it is logged as unexpected.
     */
    public static RuntimeException fromDatabase(DataAccessException error) {
        String sqlite = error.getSqliteMessage();
        if (sqlite != null && sqlite.contains("SQLITE_CONSTRAINT_TRIGGER")) {
            Matcher text = TRIGGER_TEXT.matcher(sqlite);
            return new BusinessRuleException(text.find() ? text.group(1) + "." : sqlite, error);
        }
        return error;
    }

    /** True if the error is the capacity trigger refusing a confirmed seat (NFR-4(3)). */
    static boolean isEventFull(DataAccessException error) {
        String sqlite = error.getSqliteMessage();
        return sqlite != null && sqlite.contains("SQLITE_CONSTRAINT_TRIGGER") && sqlite.contains("Event is full");
    }
}
