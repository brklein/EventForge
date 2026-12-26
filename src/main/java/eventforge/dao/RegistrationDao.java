package eventforge.dao;

import eventforge.model.Registration;
import eventforge.model.RegistrationStatus;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Reads and writes the registrations table (UC-5, UC-5a, UC-6, UC-7). Uses the event/status index (NFR-1). */
public class RegistrationDao implements Dao<Registration> {
    private static final String COLUMNS = "r.registration_id, r.attendee_id, r.event_id, r.status, r.registered_at, "
            + "r.checked_in_at, r.promotion_notice";

    @Override
    public Optional<Registration> findById(Connection connection, int id) {
        return query(connection, "SELECT " + COLUMNS + " FROM registrations r WHERE r.registration_id = ?", id)
                .stream().findFirst();
    }

    @Override
    public List<Registration> findAll(Connection connection) {
        return query(connection, "SELECT " + COLUMNS + " FROM registrations r ORDER BY r.registration_id");
    }

    /** Saves a new registration. The capacity trigger aborts a CONFIRMED insert when the event is full. */
    @Override
    public Registration insert(Connection connection, Registration registration) {
        String sql = "INSERT INTO registrations (attendee_id, event_id, status, registered_at, checked_in_at, "
                + "promotion_notice) VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, registration.getAttendeeId());
            statement.setInt(2, registration.getEventId());
            statement.setString(3, registration.getStatus().name());
            statement.setString(4, SqlValues.toText(registration.getRegisteredAt()));
            statement.setString(5, SqlValues.toText(registration.getCheckedInAt()));
            statement.setInt(6, registration.hasPromotionNotice() ? 1 : 0);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                registration.setRegistrationId(keys.getInt(1));
            }
            return registration;
        } catch (SQLException e) {
            throw new DataAccessException("Could not save registration", e);
        }
    }

    @Override
    public void update(Connection connection, Registration registration) {
        String sql = "UPDATE registrations SET status = ?, checked_in_at = ?, promotion_notice = ? "
                + "WHERE registration_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, registration.getStatus().name());
            statement.setString(2, SqlValues.toText(registration.getCheckedInAt()));
            statement.setInt(3, registration.hasPromotionNotice() ? 1 : 0);
            statement.setInt(4, registration.getRegistrationId());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not update registration " + registration.getRegistrationId(), e);
        }
    }

    @Override
    public void delete(Connection connection, int id) {
        String sql = "DELETE FROM registrations WHERE registration_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not delete registration " + id, e);
        }
    }

    /** Returns the attendee's registration for an event, or empty (UC-5 alt 2a). */
    public Optional<Registration> findByAttendeeAndEvent(Connection connection, int attendeeId, int eventId) {
        return query(connection, "SELECT " + COLUMNS + " FROM registrations r WHERE r.attendee_id = ? "
                + "AND r.event_id = ?", attendeeId, eventId).stream().findFirst();
    }

    /** Returns all of one attendee's registrations, ordered by event date and time (UC-6 step 1). */
    public List<Registration> findByAttendee(Connection connection, int attendeeId) {
        return query(connection, "SELECT " + COLUMNS + " FROM registrations r JOIN events e ON e.event_id = r.event_id "
                + "WHERE r.attendee_id = ? ORDER BY e.event_date, e.start_time, r.registration_id", attendeeId);
    }

    /** Counts CONFIRMED registrations for an event: the seat-count check of UC-5 step 3. */
    public int countConfirmed(Connection connection, int eventId) {
        String sql = "SELECT COUNT(*) FROM registrations WHERE event_id = ? AND status = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, eventId);
            statement.setString(2, RegistrationStatus.CONFIRMED.name());
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getInt(1) : 0;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not count seats for event " + eventId, e);
        }
    }

    /** Returns the oldest WAITLISTED registration for an event (by registered_at, then ID), or empty (UC-6 step 5). */
    public Optional<Registration> findFirstWaitlisted(Connection connection, int eventId) {
        return query(connection, "SELECT " + COLUMNS + " FROM registrations r WHERE r.event_id = ? AND r.status = ? "
                        + "ORDER BY r.registered_at, r.registration_id LIMIT 1",
                eventId, RegistrationStatus.WAITLISTED.name()).stream().findFirst();
    }

    /** Changes a registration's status and promotion notice flag, for waitlist promotion (UC-6 step 5). */
    public void updateStatus(Connection connection, int registrationId, RegistrationStatus status,
                             boolean promotionNotice) {
        String sql = "UPDATE registrations SET status = ?, promotion_notice = ? WHERE registration_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status.name());
            statement.setInt(2, promotionNotice ? 1 : 0);
            statement.setInt(3, registrationId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not change registration " + registrationId, e);
        }
    }

    /** Clears the promotion notice once the attendee has seen the message (Design §6.3). */
    public void clearPromotionNotice(Connection connection, int registrationId) {
        String sql = "UPDATE registrations SET promotion_notice = 0 WHERE registration_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, registrationId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not clear the notice on registration " + registrationId, e);
        }
    }

    /** Records event-level check-in by setting checked_in_at (UC-7). */
    public void setCheckedIn(Connection connection, int registrationId, LocalDateTime checkedInAt) {
        String sql = "UPDATE registrations SET checked_in_at = ? WHERE registration_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, SqlValues.toText(checkedInAt));
            statement.setInt(2, registrationId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not check in registration " + registrationId, e);
        }
    }

    /** Runs a SELECT with the given parameters and maps every row. */
    private static List<Registration> query(Connection connection, String sql, Object... params) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                statement.setObject(i + 1, params[i]);
            }
            try (ResultSet rows = statement.executeQuery()) {
                List<Registration> registrations = new ArrayList<>();
                while (rows.next()) {
                    registrations.add(map(rows));
                }
                return registrations;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not read registrations", e);
        }
    }

    /** Builds a Registration from the current row. */
    private static Registration map(ResultSet row) throws SQLException {
        return new Registration(row.getInt("registration_id"), row.getInt("attendee_id"), row.getInt("event_id"),
                RegistrationStatus.valueOf(row.getString("status")),
                SqlValues.toDateTime(row.getString("registered_at")),
                SqlValues.toDateTime(row.getString("checked_in_at")), row.getInt("promotion_notice") == 1);
    }
}
