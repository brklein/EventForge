package eventforge.dao;

import eventforge.model.Attendee;
import eventforge.model.BadgeType;
import eventforge.model.EventAttendance;
import eventforge.model.RoomUtilization;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Read-only summary queries for the Administrative Dashboard (UC-8). Each report is one aggregate query
 * so a full convention renders within 5 seconds (NFR-1). Null filter arguments mean "no filter".
 */
public class ReportDao {
    /** Attendees of a convention, optionally only one badge type, ordered by last name then first name. */
    public List<Attendee> attendeeList(Connection connection, int conventionId, BadgeType badgeType) {
        String sql = "SELECT attendee_id, convention_id, first_name, last_name, email, phone, badge_type, "
                + "checked_in_at FROM attendees WHERE convention_id = ? "
                + (badgeType == null ? "" : "AND badge_type = ? ")
                + "ORDER BY last_name, first_name, attendee_id";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, conventionId);
            if (badgeType != null) {
                statement.setString(2, badgeType.name());
            }
            try (ResultSet rows = statement.executeQuery()) {
                List<Attendee> result = new ArrayList<>();
                while (rows.next()) {
                    result.add(new Attendee(rows.getInt("attendee_id"), rows.getInt("convention_id"),
                            rows.getString("first_name"), rows.getString("last_name"), rows.getString("email"),
                            rows.getString("phone"), BadgeType.valueOf(rows.getString("badge_type")),
                            SqlValues.toDateTime(rows.getString("checked_in_at"))));
                }
                return result;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not build the attendee list report", e);
        }
    }

    /**
     * Confirmed, waitlisted and checked-in counts for every event between two dates (inclusive), optionally one
     * event only. Unassigned events are included with a null room name. Ordered by date, then start time.
     */
    public List<EventAttendance> eventAttendance(Connection connection, LocalDate from, LocalDate to,
                                                 Integer eventId) {
        String sql = "SELECT e.event_id, e.name, e.event_date, rm.name AS room_name, e.max_capacity, "
                + "COALESCE(SUM(r.status = 'CONFIRMED'), 0) AS confirmed, "
                + "COALESCE(SUM(r.status = 'WAITLISTED'), 0) AS waitlisted, "
                + "COALESCE(SUM(r.checked_in_at IS NOT NULL), 0) AS checked_in "
                + "FROM events e "
                + "LEFT JOIN rooms rm ON rm.room_id = e.room_id "
                + "LEFT JOIN registrations r ON r.event_id = e.event_id "
                + "WHERE e.event_date BETWEEN ? AND ? "
                + (eventId == null ? "" : "AND e.event_id = ? ")
                + "GROUP BY e.event_id "
                + "ORDER BY e.event_date, e.start_time, e.event_id";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, from.toString());
            statement.setString(2, to.toString());
            if (eventId != null) {
                statement.setInt(3, eventId);
            }
            try (ResultSet rows = statement.executeQuery()) {
                List<EventAttendance> result = new ArrayList<>();
                while (rows.next()) {
                    result.add(new EventAttendance(rows.getInt("event_id"), rows.getString("name"),
                            LocalDate.parse(rows.getString("event_date")), rows.getString("room_name"),
                            rows.getInt("max_capacity"), rows.getInt("confirmed"), rows.getInt("waitlisted"),
                            rows.getInt("checked_in")));
                }
                return result;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not build the event attendance report", e);
        }
    }

    /**
     * Scheduled events, minutes and confirmed seats per room between two dates (inclusive). Every room is listed,
     * including rooms with no events (zeros), ordered by room name.
     */
    public List<RoomUtilization> roomUtilization(Connection connection, LocalDate from, LocalDate to) {
        // The inner query gives one row per scheduled event in range, with its length in minutes and its
        // confirmed seats; the LEFT JOIN keeps rooms that have none.
        String sql = "SELECT rm.room_id, rm.name, rm.capacity, "
                + "COUNT(ev.event_id) AS events, COALESCE(SUM(ev.minutes), 0) AS minutes, "
                + "COALESCE(SUM(ev.seats), 0) AS seats "
                + "FROM rooms rm LEFT JOIN ("
                + "  SELECT e.event_id, e.room_id, "
                + "    CAST((julianday('2000-01-01 ' || e.end_time) - julianday('2000-01-01 ' || e.start_time))"
                + "      * 1440 + 0.5 AS INTEGER) AS minutes, "
                + "    (SELECT COUNT(*) FROM registrations r WHERE r.event_id = e.event_id "
                + "       AND r.status = 'CONFIRMED') AS seats "
                + "  FROM events e WHERE e.status = 'SCHEDULED' AND e.event_date BETWEEN ? AND ?"
                + ") ev ON ev.room_id = rm.room_id "
                + "GROUP BY rm.room_id "
                + "ORDER BY rm.name, rm.room_id";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, from.toString());
            statement.setString(2, to.toString());
            try (ResultSet rows = statement.executeQuery()) {
                List<RoomUtilization> result = new ArrayList<>();
                while (rows.next()) {
                    result.add(new RoomUtilization(rows.getInt("room_id"), rows.getString("name"),
                            rows.getInt("capacity"), rows.getInt("events"), rows.getInt("minutes"),
                            rows.getInt("seats")));
                }
                return result;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not build the room utilization report", e);
        }
    }
}
