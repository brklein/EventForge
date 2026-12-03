package eventforge.dao;

import eventforge.model.Attendee;
import eventforge.model.BadgeType;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Reads and writes the attendees table (UC-1, UC-7). Searches use the name and email indexes (NFR-1). */
public class AttendeeDao implements Dao<Attendee> {
    private static final String COLUMNS =
            "attendee_id, convention_id, first_name, last_name, email, phone, badge_type, checked_in_at";
    private static final String ORDER = " ORDER BY last_name, first_name, attendee_id";

    @Override
    public Optional<Attendee> findById(Connection connection, int id) {
        List<Attendee> found = query(connection, "SELECT " + COLUMNS + " FROM attendees WHERE attendee_id = ?", id);
        return found.stream().findFirst();
    }

    @Override
    public List<Attendee> findAll(Connection connection) {
        return query(connection, "SELECT " + COLUMNS + " FROM attendees" + ORDER);
    }

    @Override
    public Attendee insert(Connection connection, Attendee attendee) {
        String sql = "INSERT INTO attendees (convention_id, first_name, last_name, email, phone, badge_type, "
                + "checked_in_at) VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bindFields(statement, attendee);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                attendee.setAttendeeId(keys.getInt(1));
            }
            return attendee;
        } catch (SQLException e) {
            throw new DataAccessException("Could not save attendee", e);
        }
    }

    @Override
    public void update(Connection connection, Attendee attendee) {
        String sql = "UPDATE attendees SET convention_id = ?, first_name = ?, last_name = ?, email = ?, phone = ?, "
                + "badge_type = ?, checked_in_at = ? WHERE attendee_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bindFields(statement, attendee);
            statement.setInt(8, attendee.getAttendeeId());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not update attendee " + attendee.getAttendeeId(), e);
        }
    }

    @Override
    public void delete(Connection connection, int id) {
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM attendees WHERE attendee_id = ?")) {
            statement.setInt(1, id);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not delete attendee " + id, e);
        }
    }

    /**
     * Finds attendees by name or badge ID for search and check-in (UC-1, UC-7 step 1).
     * A whole number is treated as a badge (attendee) ID; other text matches the start of the first or last name,
     * ignoring case. Results are ordered by last name, then first name.
     */
    public List<Attendee> search(Connection connection, String query) {
        String text = query == null ? "" : query.trim();
        if (text.isEmpty()) {
            return List.of();
        }
        if (text.matches("\\d+")) {
            try {
                return findById(connection, Integer.parseInt(text)).map(List::of).orElse(List.of());
            } catch (NumberFormatException e) {          // digits too long for an int: no such badge
                return List.of();
            }
        }
        // LIKE ignores case for English letters. Escape % and _ so they are matched literally, not as wildcards.
        String prefix = text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return query(connection, "SELECT " + COLUMNS + " FROM attendees "
                + "WHERE first_name LIKE ? ESCAPE '\\' OR last_name LIKE ? ESCAPE '\\'" + ORDER, prefix, prefix);
    }

    /** Returns attendees with the same first and last name, or the same email, ignoring case (UC-1 alt 5a). */
    public List<Attendee> findPossibleDuplicates(Connection connection, String firstName, String lastName,
                                                 String email) {
        return query(connection, "SELECT " + COLUMNS + " FROM attendees "
                + "WHERE (lower(first_name) = lower(?) AND lower(last_name) = lower(?)) OR lower(email) = lower(?)"
                + ORDER, trim(firstName), trim(lastName), trim(email));
    }

    /** Records convention-level check-in by setting checked_in_at (UC-7 step 4). */
    public void setCheckedIn(Connection connection, int attendeeId, LocalDateTime checkedInAt) {
        String sql = "UPDATE attendees SET checked_in_at = ? WHERE attendee_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, SqlValues.toText(checkedInAt));
            statement.setInt(2, attendeeId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not check in attendee " + attendeeId, e);
        }
    }

    /** Sets parameters 1–7 in table column order, shared by insert and update. */
    private static void bindFields(PreparedStatement statement, Attendee attendee) throws SQLException {
        statement.setInt(1, attendee.getConventionId());
        statement.setString(2, attendee.getFirstName());
        statement.setString(3, attendee.getLastName());
        statement.setString(4, attendee.getEmail());
        statement.setString(5, attendee.getPhone());
        statement.setString(6, attendee.getBadgeType().name());
        statement.setString(7, SqlValues.toText(attendee.getCheckedInAt()));
    }

    /** Runs a SELECT with the given parameters and maps every row. */
    private static List<Attendee> query(Connection connection, String sql, Object... params) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                statement.setObject(i + 1, params[i]);
            }
            try (ResultSet rows = statement.executeQuery()) {
                List<Attendee> attendees = new ArrayList<>();
                while (rows.next()) {
                    attendees.add(map(rows));
                }
                return attendees;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not read attendees", e);
        }
    }

    /** Builds an Attendee from the current row. */
    private static Attendee map(ResultSet row) throws SQLException {
        return new Attendee(row.getInt("attendee_id"), row.getInt("convention_id"), row.getString("first_name"),
                row.getString("last_name"), row.getString("email"), row.getString("phone"),
                BadgeType.valueOf(row.getString("badge_type")), SqlValues.toDateTime(row.getString("checked_in_at")));
    }

    private static String trim(String text) {
        return text == null ? "" : text.trim();
    }
}
