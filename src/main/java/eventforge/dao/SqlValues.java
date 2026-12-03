package eventforge.dao;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * Converts Java date-time values to and from the text format stored in SQLite (Design §5.1):
 * timestamps as YYYY-MM-DDTHH:MM:SS. Shared by the DAOs so every table stores times the same way.
 */
final class SqlValues {
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private SqlValues() { }           // static helpers only

    /** Formats a timestamp for storage, dropping fractions of a second; null stays null. */
    static String toText(LocalDateTime value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.SECONDS).format(TIMESTAMP);
    }

    /** Reads a stored timestamp; null stays null. */
    static LocalDateTime toDateTime(String text) {
        return text == null ? null : LocalDateTime.parse(text);
    }
}
